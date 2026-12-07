<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\User;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Hash;

/** H-12: accounts are created by an administrator (artisan); there is no public sign-up. */
class AuthController extends Controller
{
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
        $token = $user->createToken($data['device_name'], ['app'], now()->addDays(config('hydromate.token_days')));
        return response()->json(['token' => $token->plainTextToken, 'expires_at' => $token->accessToken->expires_at]
            + $this->profile($user))->header('Cache-Control', 'no-store');
    }

    public function logout(Request $request): JsonResponse
    {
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
