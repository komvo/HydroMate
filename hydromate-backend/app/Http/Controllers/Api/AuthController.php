<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\User;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Hash;

/** H-12: app sign-in. D86: anyone may create an account; towers are only reached by claiming them. */
class AuthController extends Controller
{
    public function register(Request $request): JsonResponse
    {
        $request->merge(['email' => strtolower(trim((string) $request->input('email')))]);
        $data = $request->validate([
            'name' => ['required', 'string', 'max:64'],
            'email' => ['required', 'string', 'email', 'max:255', 'unique:users,email'],
            'password' => ['required', 'string', 'min:10', 'max:255'],
            'device_name' => ['required', 'string', 'max:64'],
        ], ['email.unique' => 'Ya existe una cuenta con ese correo.', 'password.min' => 'La contraseña debe tener al menos 10 caracteres.']);
        $user = User::create(['name' => trim($data['name']), 'email' => $data['email'], 'password' => $data['password']]);
        return $this->issue($user, $data['device_name'], 201);
    }

    public function login(Request $request): JsonResponse
    {
        $data = $request->validate([
            'email' => ['required', 'string', 'email', 'max:255'],
            'password' => ['required', 'string', 'max:255'],
            'device_name' => ['required', 'string', 'max:64'],
        ]);
        $user = User::where('email', strtolower($data['email']))->first();
        // Same answer for unknown email and wrong password.
        if (! $user || ! Hash::check($data['password'], $user->password)) {
            return response()->json(['message' => 'Correo o contraseña incorrectos.'], 401);
        }
        return $this->issue($user, $data['device_name']);
    }

    private function issue(User $user, string $deviceName, int $status = 200): JsonResponse
    {
        $token = $user->createToken($deviceName, ['app'], now()->addDays(config('hydromate.token_days')));
        return response()->json(['token' => $token->plainTextToken, 'expires_at' => $token->accessToken->expires_at]
            + $this->profile($user), $status)->header('Cache-Control', 'no-store');
    }

    public function logout(Request $request): JsonResponse
    {
        // D87: this phone stops receiving alerts of the account.
        \App\Models\PushToken::where('access_token_id', $request->user()->currentAccessToken()->id)->delete();
        $request->user()->currentAccessToken()->delete();
        return response()->json(['status' => 'ok']);
    }

    public function me(Request $request): JsonResponse
    {
        return response()->json($this->profile($request->user()))->header('Cache-Control', 'no-store');
    }

    private function profile(User $user): array
    {
        return [
            'user' => ['id' => $user->id, 'name' => $user->name, 'email' => $user->email],
            'devices' => $user->devices()->orderBy('devices.name')->get()->map(fn ($device) => [
                'device_id' => $device->device_id, 'name' => $device->name, 'role' => $device->pivot->role,
            ])->values(),
        ];
    }
}
