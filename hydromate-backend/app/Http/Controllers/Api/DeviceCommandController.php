<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\DeviceCommand;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Gate;
use Illuminate\Validation\Rule;

/**
 * H-13 / D83: remote control hm-control-1. The API only records and relays a closed set of
 * requests; the ESP32 decides with its local interlocks and its answer is stored as received.
 */
class DeviceCommandController extends Controller
{
    public function store(Request $request, string $deviceId): JsonResponse
    {
        Gate::authorize('device.operate', $deviceId);
        $data = $request->validate([
            'action' => ['required', 'string', Rule::in(DeviceCommand::ACTIONS)],
            'seconds' => ['prohibited_unless:action,pump_pause', 'required_if:action,pump_pause', 'integer', 'between:10,1800'],
            'enabled' => ['prohibited_unless:action,dosing_auto', 'required_if:action,dosing_auto', 'boolean:strict'],
            'channel' => ['prohibited_unless:action,dose_pulse', 'required_if:action,dose_pulse', 'string', Rule::in(['A', 'B', 'UP', 'DOWN'])],
            'ms' => ['prohibited_unless:action,dose_pulse', 'required_if:action,dose_pulse', 'integer', 'between:100,5000'],
            // D87: lamp override (firmware 17/12): on, off or back to automatic by the BH1750.
            'mode' => ['prohibited_unless:action,light', 'required_if:action,light', 'string', Rule::in(['on', 'off', 'auto'])],
        ]);
        $unknown = array_diff(array_keys($request->all()), ['action', 'seconds', 'enabled', 'channel', 'ms', 'mode']);
        if ($unknown !== []) {
            return response()->json(['message' => 'Parámetros no admitidos: '.implode(', ', $unknown)], 422);
        }
        $command = Cache::lock('device-command-lock:'.$deviceId, 3)->get(function () use ($deviceId, $data, $request) {
            // One command in flight per tower; the ESP32 also rejects a second one with BUSY.
            $active = DeviceCommand::where('device_id', $deviceId)->whereIn('status', ['pending', 'sent'])
                ->where('expires_at', '>', now())->exists();
            if ($active) {
                return null;
            }
            return DeviceCommand::create(['device_id' => $deviceId, 'user_id' => $request->user()->id,
                'action' => $data['action'], 'params' => array_diff_key($data, ['action' => true]),
                'status' => 'pending', 'expires_at' => now()->addSeconds(DeviceCommand::LIFETIME_SECONDS)]);
        });
        if (! $command) {
            return response()->json(['message' => 'Hay otra orden en curso para esta torre.'], 409);
        }
        return response()->json($command->toApi(), 202)->header('Cache-Control', 'no-store');
    }

    public function show(string $commandId): JsonResponse
    {
        $command = DeviceCommand::find($commandId);
        if (! $command) {
            return response()->json(['message' => 'Orden no encontrada.'], 404);
        }
        Gate::authorize('device.view', $command->device_id);
        return response()->json($command->toApi())->header('Cache-Control', 'no-store');
    }

    /**
     * D87: last lamp state the tower confirmed. Telemetry does not carry it; every hm-control-1
     * answer from firmware 17/12 on does, so the newest answered command is the truth.
     */
    public function lights(string $deviceId): JsonResponse
    {
        Gate::authorize('device.view', $deviceId);
        $last = DeviceCommand::where('device_id', $deviceId)->whereNotNull('answered_at')
            ->whereNotNull('result->light_mode')->latest('answered_at')->first();
        return response()->json($last ? ['device_id' => $deviceId, 'light' => $last->result['light'] ?? null,
            'light_on' => $last->result['light_on'] ?? null, 'light_mode' => $last->result['light_mode'] ?? null,
            'confirmed_at' => $last->answered_at, 'command_id' => $last->id, 'action' => $last->action]
            : ['device_id' => $deviceId, 'light' => null, 'light_on' => null, 'light_mode' => null, 'confirmed_at' => null])
            ->header('Cache-Control', 'no-store');
    }

    /** Bridge: commands waiting to be published. */
    public function pending(): JsonResponse
    {
        $items = DeviceCommand::where('status', 'pending')->where('expires_at', '>', now())
            ->orderBy('created_at')->limit(50)->get()->map(fn (DeviceCommand $c) => [
                'id' => $c->id, 'device_id' => $c->device_id, 'action' => $c->action,
                'params' => $c->params, 'expires_at' => $c->expires_at->getTimestamp(),
            ]);
        return response()->json($items)->header('Cache-Control', 'no-store');
    }

    /** Bridge: the MQTT publish succeeded. */
    public function sent(string $commandId): JsonResponse
    {
        $updated = DeviceCommand::whereKey($commandId)->where('status', 'pending')
            ->update(['status' => 'sent', 'sent_at' => now()]);
        return response()->json(['updated' => $updated]);
    }

    /** Bridge: the answer published by the ESP32 on hydromate/{device}/commands/result. */
    public function result(Request $request, string $commandId): JsonResponse
    {
        $data = $request->validate([
            'v' => ['required', 'in:hm-control-1'],
            'id' => ['required', 'uuid'],
            'device_id' => ['required', 'string', 'max:64'],
            'status' => ['required', 'in:accepted,rejected'],
            'reason' => ['required', 'string', 'max:32', 'regex:/^[A-Z_]+$/'],
            'pump' => ['nullable', 'in:BLOCKED_LOW_LEVEL,WAITING_RESTART,RUNNING,CYCLE_OFF,PAUSED'],
            'dosing_phase' => ['nullable', 'in:IDLE,OPENING,OPEN,CLOSING,AB_GAP,MIXING'],
            'dosing_channel' => ['nullable', 'in:NONE,A,B,PH_UP,PH_DOWN'],
            'dosing_auto' => ['nullable', 'boolean:strict'],
            'dosing_fault' => ['nullable', 'in:NONE,INTERRUPTED_AT_BOOT,STORAGE,NO_RESPONSE_PH,NO_RESPONSE_TDS,WRONG_DIRECTION'],
            'light' => ['nullable', 'in:DARK,BRIGHT,DAY,NIGHT,NO_CLOCK,FORCED_ON,FORCED_OFF'],
            'light_on' => ['nullable', 'boolean:strict'],
            'light_mode' => ['nullable', 'in:AUTO,ON,OFF'],
        ]);
        $command = DeviceCommand::find($commandId);
        if (! $command || $data['id'] !== $commandId || $data['device_id'] !== $command->device_id) {
            return response()->json(['message' => 'La respuesta no corresponde a una orden de esta torre.'], 404);
        }
        if (in_array($command->status, ['accepted', 'rejected'], true)) {
            return response()->json(['updated' => 0]); // repeated answer
        }
        // Stored even after expiry: the device's answer is the truth about what happened.
        $command->update(['status' => $data['status'], 'reason' => $data['reason'], 'answered_at' => now(),
            'result' => array_intersect_key($data, array_flip(['pump', 'dosing_phase', 'dosing_channel', 'dosing_auto', 'dosing_fault',
                'light', 'light_on', 'light_mode']))]);
        return response()->json(['updated' => 1]);
    }
}
