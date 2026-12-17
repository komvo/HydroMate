<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\Alert;
use App\Models\CropProfile;
use App\Models\DeviceLimit;
use App\Models\Measurement;
use App\Services\AlertEvaluator;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Gate;

/** D87: per-tower limits, alerts, active crop profile and estimated energy. */
class TowerCareController extends Controller
{
    public function limits(string $deviceId): JsonResponse
    {
        Gate::authorize('device.view', $deviceId);
        return response()->json(DeviceLimit::for($deviceId)->toApi())->header('Cache-Control', 'no-store');
    }

    public function updateLimits(Request $request, string $deviceId): JsonResponse
    {
        Gate::authorize('device.operate', $deviceId);
        $data = $request->validate([
            'ph_min' => ['required', 'numeric', 'between:0,14'], 'ph_max' => ['required', 'numeric', 'between:0,14', 'gt:ph_min'],
            'tds_min' => ['required', 'numeric', 'between:0,5000'], 'tds_max' => ['required', 'numeric', 'between:0,5000', 'gt:tds_min'],
            'water_temp_min' => ['required', 'numeric', 'between:0,50'],
            'water_temp_max' => ['required', 'numeric', 'between:0,50', 'gt:water_temp_min'],
            'light_min' => ['present', 'nullable', 'numeric', 'between:0,200000'],
            'light_max' => ['present', 'nullable', 'numeric', 'between:0,200000'],
            'offline_minutes' => ['sometimes', 'integer', 'between:2,1440'],
        ]);
        if ($data['light_min'] !== null && $data['light_max'] !== null && $data['light_max'] <= $data['light_min']) {
            return response()->json(['message' => 'La luz máxima debe ser mayor que la mínima.',
                'errors' => ['light_max' => ['La luz máxima debe ser mayor que la mínima.']]], 422);
        }
        $limits = DeviceLimit::for($deviceId);
        // Edited by hand: the ranges no longer come from a profile.
        $limits->fill($data + ['updated_by' => $request->user()->id, 'crop_profile_id' => null])->save();
        return response()->json($limits->fresh()->toApi());
    }

    public function activateProfile(Request $request, string $deviceId): JsonResponse
    {
        Gate::authorize('device.operate', $deviceId);
        $data = $request->validate(['profile_id' => ['required', 'integer']]);
        $profile = CropProfile::find($data['profile_id']);
        if (! $profile || ! $profile->visibleTo($request->user())) {
            return response()->json(['message' => 'Perfil no encontrado.'], 404);
        }
        $limits = DeviceLimit::for($deviceId);
        $limits->fill(['ph_min' => $profile->ph_min, 'ph_max' => $profile->ph_max, 'tds_min' => $profile->tds_min,
            'tds_max' => $profile->tds_max, 'water_temp_min' => $profile->water_temp_min,
            'water_temp_max' => $profile->water_temp_max, 'crop_profile_id' => $profile->id,
            'updated_by' => $request->user()->id])->save();
        return response()->json($limits->fresh()->toApi() + ['firmware_targets_unchanged' => true]);
    }

    public function alerts(Request $request, string $deviceId): JsonResponse
    {
        Gate::authorize('device.view', $deviceId);
        $filters = $request->validate(['status' => ['sometimes', 'in:open,closed,all'], 'limit' => ['sometimes', 'integer', 'between:1,200']]);
        // The scheduler checks every minute; checking here too keeps the app right if it is down.
        app(AlertEvaluator::class)->checkOffline($deviceId);
        $status = $filters['status'] ?? 'all';
        $items = Alert::where('device_id', $deviceId)->when($status !== 'all', fn ($q) => $q->where('status', $status))
            ->orderByRaw("CASE WHEN status = 'open' THEN 0 ELSE 1 END")->orderByDesc('opened_at')->orderByDesc('id')
            ->limit($filters['limit'] ?? 50)->get();
        return response()->json(['device_id' => $deviceId,
            'open_count' => Alert::where('device_id', $deviceId)->where('status', 'open')->count(),
            'alerts' => $items->map->toApi()->values()])->header('Cache-Control', 'no-store');
    }

    /**
     * D87 (RF-26): ESTIMATED energy, never measured. Pump time is integrated from the telemetry
     * samples that reported pump RUNNING (gaps over 2 min are not counted); 25 W nominal.
     * Lamp time cannot be estimated: periodic telemetry does not carry the lamp state.
     */
    public function energy(Request $request, string $deviceId): JsonResponse
    {
        Gate::authorize('device.view', $deviceId);
        $days = (int) ($request->validate(['days' => ['sometimes', 'integer', 'between:1,31']])['days'] ?? 7);
        $tz = config('hydromate.local_timezone');
        $from = now()->setTimezone($tz)->startOfDay()->subDays($days - 1);
        $rows = Measurement::where('device_id', $deviceId)->whereNotNull('actuators')
            ->where('created_at', '>=', $from->copy()->setTimezone('UTC'))
            ->get(['captured_at', 'created_at', 'actuators'])
            ->map(fn ($m) => [($m->captured_at ?? $m->created_at)->getTimestamp(), $m->actuators['pump'] ?? null])
            ->sortBy(0)->values();
        $perDay = [];
        for ($i = 0; $i < $days; $i++) {
            $perDay[$from->copy()->addDays($i)->toDateString()] = 0;
        }
        for ($i = 0; $i + 1 < $rows->count(); $i++) {
            [$t, $pump] = $rows[$i];
            $gap = $rows[$i + 1][0] - $t;
            if ($pump === 'RUNNING' && $gap > 0 && $gap <= 120) {
                $day = \Illuminate\Support\Carbon::createFromTimestamp($t, $tz)->toDateString();
                if (isset($perDay[$day])) {
                    $perDay[$day] += $gap;
                }
            }
        }
        $watts = 25;
        return response()->json(['device_id' => $deviceId, 'estimated' => true, 'pump_watts' => $watts,
            'basis' => 'Tiempo con la bomba en RUNNING según la telemetría × 25 W nominales. No es una medición.',
            'lights' => 'Sin estimar: la telemetría periódica no informa si la lámpara está prendida (necesita firmware).',
            'days' => collect($perDay)->map(fn ($s, $d) => ['date' => $d, 'pump_minutes' => round($s / 60, 1),
                'pump_wh' => round($s / 3600 * $watts, 1)])->values(),
            'total_wh' => round(array_sum($perDay) / 3600 * $watts, 1)]);
    }
}
