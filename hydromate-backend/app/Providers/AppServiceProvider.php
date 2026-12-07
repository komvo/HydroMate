<?php

namespace App\Providers;

use App\Models\User;
use Illuminate\Auth\Access\Response;
use Illuminate\Cache\RateLimiting\Limit;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Gate;
use Illuminate\Support\Facades\RateLimiter;
use Illuminate\Support\ServiceProvider;

class AppServiceProvider extends ServiceProvider
{
    public function register(): void
    {
        //
    }

    public function boot(): void
    {
        // H-12: per-tower authorization. Without access the tower "does not exist" (404), so
        // other users' tower identifiers cannot be discovered.
        Gate::define('device.view', fn (User $user, string $deviceId) => $user->roleFor($deviceId) !== null
            ? Response::allow() : Response::denyAsNotFound());
        // Actions on the tower (today: request a fresh reading; later: remote control, H-13).
        Gate::define('device.operate', function (User $user, string $deviceId) {
            $role = $user->roleFor($deviceId);
            if ($role === null) {
                return Response::denyAsNotFound();
            }
            return in_array($role, ['owner', 'operator'], true)
                ? Response::allow() : Response::deny('Tu rol en esta torre es solo de lectura.');
        });

        RateLimiter::for('login', fn (Request $request) => [
            Limit::perMinute(5)->by(strtolower((string) $request->input('email')).'|'.$request->ip()),
            Limit::perMinute(20)->by($request->ip()),
        ]);
    }
}
