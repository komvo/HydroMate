<?php

namespace App\Services;

use App\Models\Alert;
use App\Models\Device;
use App\Models\DeviceLimit;
use App\Models\Measurement;
use Illuminate\Support\Facades\Log;

/**
 * D87: opens and closes alerts from each stored measurement and from the offline check.
 * One open alert per (tower, type, variable); a push goes out only when an alert opens.
 */
class AlertEvaluator
{
    public function __construct(private PushNotifier $push) {}

    public function evaluate(Measurement $m): void
    {
        $synthetic = str_starts_with($m->device_id, 'test-') || in_array('synthetic_test', $m->reason ?? [], true);
        if ($synthetic || ! is_array($m->sources)) {
            return; // v1 rows and test data never alert
        }
        // Any reception means the tower is talking again.
        $this->resolve($m->device_id, 'offline', null);
        $captured = $m->captured_at ?? $m->created_at;
        if ($captured && $captured->lt(now()->subMinutes(config('hydromate.alert_fresh_minutes')))) {
            return; // replay of the offline queue: history, not the present state
        }
        $limits = DeviceLimit::for($m->device_id);
        $daytime = $this->daytime();
        foreach (DeviceLimit::RANGES as $variable => [$minKey, $maxKey]) {
            $source = $m->sources[$variable] ?? null;
            if ($source === 'invalid') {
                $this->raise($m, 'sensor_invalid', $variable);
                continue;
            }
            if ($source !== 'real') {
                if ($source === 'unavailable') {
                    $this->resolve($m->device_id, 'sensor_invalid', $variable);
                }
                continue; // simulated or unknown: no judgement
            }
            $this->resolve($m->device_id, 'sensor_invalid', $variable);
            $value = $m->{$variable};
            $min = $limits->{$minKey};
            $max = $limits->{$maxKey};
            if ($value === null || ($min === null && $max === null) || ($variable === 'light_lux' && ! $daytime)) {
                $this->resolve($m->device_id, 'out_of_range', $variable); // light is not judged at night
                continue;
            }
            if (($min !== null && $value < $min) || ($max !== null && $value > $max)) {
                $this->raise($m, 'out_of_range', $variable, $value, $min, $max);
            } else {
                $this->resolve($m->device_id, 'out_of_range', $variable);
            }
        }
        if (($m->sources['water_present'] ?? null) === 'invalid') {
            $this->raise($m, 'sensor_invalid', 'water_present');
        } elseif (($m->sources['water_present'] ?? null) === 'real') {
            $this->resolve($m->device_id, 'sensor_invalid', 'water_present');
        }
        $actuators = $m->actuators ?? [];
        if (isset($actuators['pump'])) {
            $actuators['pump'] === 'BLOCKED_LOW_LEVEL'
                ? $this->raise($m, 'low_level', null) : $this->resolve($m->device_id, 'low_level', null);
        }
        if (isset($actuators['dosing_fault'])) {
            $actuators['dosing_fault'] !== 'NONE'
                ? $this->raise($m, 'dosing_fault', null, detail: $actuators['dosing_fault'])
                : $this->resolve($m->device_id, 'dosing_fault', null);
        }
    }

    /** Scheduled every minute: a registered tower that stopped reporting gets an "offline" alert. */
    public function checkOffline(?string $only = null): int
    {
        $opened = 0;
        $devices = Device::query()->when($only, fn ($q) => $q->where('device_id', $only))->pluck('device_id');
        foreach ($devices as $deviceId) {
            $last = Measurement::where('device_id', $deviceId)->max('created_at');
            if ($last === null) {
                continue; // never reported: nothing to lose yet
            }
            $minutes = DeviceLimit::for($deviceId)->offline_minutes;
            $age = now()->getTimestamp() - \Illuminate\Support\Carbon::parse($last, 'UTC')->getTimestamp();
            if ($age > $minutes * 60) {
                $opened += $this->open($deviceId, 'offline', null, detail: (string) $minutes) ? 1 : 0;
            } else {
                $this->resolve($deviceId, 'offline', null);
            }
        }
        return $opened;
    }

    private function daytime(): bool
    {
        [$from, $to] = config('hydromate.light_check_hours');
        $hour = (int) now()->setTimezone(config('hydromate.local_timezone'))->format('G');
        return $hour >= $from && $hour < $to;
    }

    private function raise(Measurement $m, string $type, ?string $variable, ?float $value = null,
                           ?float $min = null, ?float $max = null, ?string $detail = null): void
    {
        $this->open($m->device_id, $type, $variable, $value, $min, $max, $detail, $m->id);
    }

    /** Returns true when a new alert was created (and pushed). */
    private function open(string $deviceId, string $type, ?string $variable, ?float $value = null, ?float $min = null,
                          ?float $max = null, ?string $detail = null, ?int $measurementId = null): bool
    {
        $values = ['value' => $value, 'limit_min' => $min, 'limit_max' => $max, 'detail' => $detail, 'measurement_id' => $measurementId];
        $current = $this->find($deviceId, $type, $variable)->where('status', 'open')->first();
        if ($current) {
            $current->update($values);
            return false;
        }
        $recent = $this->find($deviceId, $type, $variable)->where('status', 'closed')
            ->where('closed_at', '>', now()->subMinutes(config('hydromate.alert_reopen_minutes')))->latest('closed_at')->first();
        if ($recent) {
            $recent->update($values + ['status' => 'open', 'closed_at' => null]);
            return false; // flapping around a limit: no second notification
        }
        $alert = Alert::create($values + ['device_id' => $deviceId, 'type' => $type, 'variable' => $variable,
            'status' => 'open', 'opened_at' => now()]);
        try {
            if ($this->push->notifyAlert($alert)) {
                $alert->update(['notified_at' => now()]);
            }
        } catch (\Throwable $error) {
            Log::warning('push_failed', ['alert' => $alert->id, 'error' => $error->getMessage()]);
        }
        return true;
    }

    private function resolve(string $deviceId, string $type, ?string $variable): void
    {
        $this->find($deviceId, $type, $variable)->where('status', 'open')->update(['status' => 'closed', 'closed_at' => now()]);
    }

    private function find(string $deviceId, string $type, ?string $variable)
    {
        return Alert::where('device_id', $deviceId)->where('type', $type)
            ->when($variable === null, fn ($q) => $q->whereNull('variable'), fn ($q) => $q->where('variable', $variable));
    }
}
