<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\Device;
use App\Support\MosquittoPassword;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Http\Response;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Str;
use Illuminate\Validation\Rule;

/**
 * D86: towers join without an administrator.
 * 1. announce (the tower, after getting Wi-Fi): proves its identity with a secret it generated
 *    and keeps in NVS (first use wins), stores the hash of its Bluetooth code and receives its
 *    own MQTT credentials (username = device_id).
 * 2. claim (the app, signed in): the user gives the tower code they typed for Bluetooth; the
 *    right code makes them owner. Knowing the code means physical access to that tower.
 * 3. mqttPasswd (only Mosquitto, with the bridge token): password lines of every tower.
 */
class DeviceProvisioningController extends Controller
{
    public function announce(Request $request): JsonResponse
    {
        $data = $request->validate([
            'device_id' => ['required', 'string', 'regex:/^[A-Za-z0-9_-]{1,64}$/', Rule::notIn(Device::RESERVED_IDS)],
            'secret' => ['required', 'string', 'regex:/^[0-9a-f]{64}$/'],
            'pop_hash' => ['required', 'string', 'regex:/^[0-9a-f]{64}$/'],
        ]);
        $password = Str::random(40);
        $result = DB::transaction(function () use ($data, $password) {
            $device = Device::where('device_id', $data['device_id'])->lockForUpdate()->first();
            if ($device && $device->secret_hash && ! Hash::check($data['secret'], $device->secret_hash)) {
                return null;
            }
            $device ??= new Device(['device_id' => $data['device_id'], 'name' => $data['device_id']]);
            // A tower created by an administrator before D86 has no secret: the first announce sets it.
            $device->secret_hash ??= Hash::make($data['secret']);
            $device->pop_hash = Hash::make($data['pop_hash']);
            $device->mqtt_password_hash = MosquittoPassword::hash($password);
            $device->announced_at = now();
            $device->save();
            return $device;
        });
        if ($result === null) {
            return response()->json(['message' => 'Otra torre ya usa este identificador.', 'code' => 'ID_TAKEN'], 409);
        }
        return response()->json([
            'device_id' => $result->device_id,
            'mqtt_username' => $result->device_id,
            'mqtt_password' => $password,
            'claimed' => $result->users()->wherePivot('role', 'owner')->exists(),
        ])->header('Cache-Control', 'no-store');
    }

    public function claim(Request $request): JsonResponse
    {
        $data = $request->validate([
            'device_id' => ['required', 'string', 'regex:/^[A-Za-z0-9_-]{1,64}$/'],
            'code' => ['required', 'string', 'min:8', 'max:64'],
            'name' => ['nullable', 'string', 'max:64'],
        ]);
        $device = Device::where('device_id', $data['device_id'])->first();
        if (! $device || ! $device->pop_hash) {
            return response()->json(['message' => 'La torre todavía no se conecta al servidor. Revisa su Wi-Fi y vuelve a intentar.',
                'code' => 'NOT_ANNOUNCED'], 404);
        }
        if (! Hash::check(hash('sha256', $device->device_id.':'.$data['code']), $device->pop_hash)) {
            return response()->json(['message' => 'El código de la torre no es correcto.', 'code' => 'BAD_CODE'], 422);
        }
        $user = $request->user();
        $device->users()->syncWithoutDetaching([$user->id => ['role' => 'owner']]);
        $device->users()->updateExistingPivot($user->id, ['role' => 'owner']);
        $name = trim((string) ($data['name'] ?? ''));
        if ($name !== '') {
            $device->update(['name' => Str::limit($name, 64, '')]);
        }
        return response()->json(['device_id' => $device->device_id, 'name' => $device->name, 'role' => 'owner']);
    }

    /**
     * The user removes a tower from their account. Only their membership goes: the tower, its
     * history and other members stay, and the same code adds it back later.
     */
    public function leave(Request $request, string $deviceId): Response
    {
        $device = Device::where('device_id', $deviceId)->first();
        if (! $device || ! $device->users()->whereKey($request->user()->id)->exists()) {
            return response()->noContent(404);
        }
        $device->users()->detach($request->user()->id);
        return response()->noContent();
    }

    public function mqttPasswd(): Response
    {
        $lines = Device::whereNotNull('mqtt_password_hash')->whereNotIn('device_id', Device::RESERVED_IDS)
            ->orderBy('device_id')->get(['device_id', 'mqtt_password_hash'])
            ->map(fn (Device $device) => $device->device_id.':'.$device->mqtt_password_hash)
            ->implode("\n");
        return response($lines === '' ? '' : $lines."\n", 200, ['Content-Type' => 'text/plain; charset=utf-8', 'Cache-Control' => 'no-store']);
    }
}
