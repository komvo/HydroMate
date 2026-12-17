<?php

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Inspiring;
use Illuminate\Support\Facades\Artisan;
use Illuminate\Support\Facades\Schedule;
use Illuminate\Support\Str;

Artisan::command('inspire', function () {
    $this->comment(Inspiring::quote());
})->purpose('Display an inspiring quote');

// ---- H-12: accounts, towers and permissions (administrator only; no public sign-up) ----

Artisan::command('hydromate:user {email} {name} {--generate : Generate and print a random password}', function () {
    $email = strtolower((string) $this->argument('email'));
    if (! filter_var($email, FILTER_VALIDATE_EMAIL)) {
        $this->error('Correo inválido.');
        return 1;
    }
    if ($this->option('generate')) {
        $password = Str::password(20, symbols: false);
    } else {
        $password = (string) $this->secret('Contraseña (mínimo 12 caracteres)');
        if (strlen($password) < 12 || $password !== (string) $this->secret('Repetir contraseña')) {
            $this->error('Contraseña corta o no coincide.');
            return 1;
        }
    }
    $user = User::updateOrCreate(['email' => $email], ['name' => (string) $this->argument('name'), 'password' => $password]);
    // A password change invalidates every app session of that account.
    $user->tokens()->delete();
    $this->info("Usuario {$user->email} listo (id {$user->id}).");
    if ($this->option('generate')) {
        $this->warn("Contraseña generada (se muestra una sola vez): {$password}");
    }
    return 0;
})->purpose('Create a HydroMate account or reset its password');

Artisan::command('hydromate:tower {device_id} {name}', function () {
    $deviceId = (string) $this->argument('device_id');
    if (! preg_match('/^[A-Za-z0-9_-]{1,64}$/', $deviceId)) {
        $this->error('device_id inválido (letras, dígitos, _ o -, hasta 64).');
        return 1;
    }
    $device = Device::updateOrCreate(['device_id' => $deviceId], ['name' => Str::limit((string) $this->argument('name'), 64, '')]);
    $this->info("Torre {$device->device_id} registrada como «{$device->name}».");
    return 0;
})->purpose('Register a tower (its telemetry device_id)');

Artisan::command('hydromate:grant {device_id} {email} {role : owner, operator o viewer}', function () {
    $role = (string) $this->argument('role');
    if (! in_array($role, Device::ROLES, true)) {
        $this->error('Rol inválido: owner, operator o viewer.');
        return 1;
    }
    $device = Device::where('device_id', $this->argument('device_id'))->first();
    $user = User::where('email', strtolower((string) $this->argument('email')))->first();
    if (! $device || ! $user) {
        $this->error('Torre o usuario inexistente (usar hydromate:tower / hydromate:user).');
        return 1;
    }
    $device->users()->syncWithoutDetaching([$user->id => ['role' => $role]]);
    $device->users()->updateExistingPivot($user->id, ['role' => $role]);
    $this->info("{$user->email} es {$role} de {$device->device_id}.");
    return 0;
})->purpose('Give a user a role on a tower');

Artisan::command('hydromate:revoke {device_id} {email}', function () {
    $device = Device::where('device_id', $this->argument('device_id'))->first();
    $user = User::where('email', strtolower((string) $this->argument('email')))->first();
    if (! $device || ! $user) {
        $this->error('Torre o usuario inexistente.');
        return 1;
    }
    $device->users()->detach($user->id);
    $this->info("{$user->email} ya no tiene acceso a {$device->device_id}.");
    return 0;
})->purpose('Remove a user from a tower');

Artisan::command('hydromate:logout-all {email}', function () {
    $user = User::where('email', strtolower((string) $this->argument('email')))->first();
    if (! $user) {
        $this->error('Usuario inexistente.');
        return 1;
    }
    \App\Models\PushToken::where('user_id', $user->id)->delete();
    $count = $user->tokens()->delete();
    $this->info("Se cerraron {$count} sesiones de {$user->email}.");
    return 0;
})->purpose('Revoke every app token of a user (lost phone)');

// D87: towers that stopped reporting get an "offline" alert (and a push); it closes when they come back.
Artisan::command('hydromate:check-offline', function () {
    $opened = app(\App\Services\AlertEvaluator::class)->checkOffline();
    $this->info("Alertas de desconexión nuevas: {$opened}");
    return 0;
})->purpose('Open or close the offline alert of every registered tower');
Schedule::command('hydromate:check-offline')->everyMinute()->withoutOverlapping();

// D87: checks Firebase end to end with the phones registered by one account.
Artisan::command('hydromate:push-test {email}', function () {
    $user = User::where('email', strtolower((string) $this->argument('email')))->first();
    if (! $user) {
        $this->error('Usuario inexistente.');
        return 1;
    }
    [$sent, $failed] = app(\App\Services\PushNotifier::class)->test($user);
    $this->info("Enviadas: {$sent}. Fallidas: {$failed}.".($sent + $failed === 0 ? ' Ese usuario no tiene teléfonos registrados (Más › Notificaciones).' : ''));
    return $failed > 0 && $sent === 0 ? 1 : 0;
})->purpose('Send a test push to every phone of an account');
