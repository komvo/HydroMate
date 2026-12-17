<?php

namespace App\Services;

use App\Models\Alert;
use App\Models\Device;
use App\Models\PushToken;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Log;

/**
 * D87: Firebase Cloud Messaging HTTP v1. The service account comes only from the private .env
 * (HYDROMATE_FCM_SERVICE_ACCOUNT_B64); without it push is off and alerts stay in the app.
 */
class PushNotifier
{
    public function account(): ?array
    {
        $raw = (string) config('hydromate.fcm_service_account_b64');
        if ($raw === '') {
            return null;
        }
        $json = json_decode((string) base64_decode($raw, true), true);
        return is_array($json) && isset($json['project_id'], $json['client_email'], $json['private_key']) ? $json : null;
    }

    public function enabled(): bool
    {
        return $this->account() !== null;
    }

    /** Sends the alert to every phone of every member of the tower. True if at least one phone got it. */
    public function notifyAlert(Alert $alert): bool
    {
        $account = $this->account();
        if (! $account) {
            return false;
        }
        $device = Device::with('users')->firstWhere('device_id', $alert->device_id);
        if (! $device) {
            return false;
        }
        $tokens = PushToken::whereIn('user_id', $device->users->pluck('id'))->pluck('token')->unique();
        if ($tokens->isEmpty()) {
            return false;
        }
        $access = $this->accessToken($account);
        $tower = $device->name ?: $device->device_id;
        $delivered = false;
        foreach ($tokens as $token) {
            $response = Http::withToken($access)->timeout(5)->connectTimeout(3)
                ->post("https://fcm.googleapis.com/v1/projects/{$account['project_id']}/messages:send", ['message' => [
                    'token' => $token,
                    'notification' => ['title' => "$tower: ".$alert->title(), 'body' => $alert->message()],
                    'data' => ['alert_id' => (string) $alert->id, 'device_id' => $alert->device_id, 'type' => $alert->type],
                    'android' => ['priority' => 'high', 'notification' => ['channel_id' => 'alerts', 'tag' => 'alert-'.$alert->id]],
                ]]);
            if ($response->successful()) {
                $delivered = true;
            } elseif ($response->status() === 404 || str_contains($response->body(), 'UNREGISTERED')
                || ($response->status() === 400 && str_contains($response->body(), 'registration token'))) {
                PushToken::where('token', $token)->delete(); // app uninstalled or token rotated
            } else {
                Log::warning('fcm_send_failed', ['status' => $response->status(), 'alert' => $alert->id]);
            }
        }
        return $delivered;
    }

    /** Test message to every phone of one account (artisan hydromate:push-test). Returns [sent, failed]. */
    public function test(\App\Models\User $user): array
    {
        $account = $this->account();
        if (! $account) {
            throw new \RuntimeException('Falta HYDROMATE_FCM_SERVICE_ACCOUNT_B64 en el .env del servidor.');
        }
        $access = $this->accessToken($account);
        $sent = $failed = 0;
        foreach (PushToken::where('user_id', $user->id)->pluck('token') as $token) {
            $response = Http::withToken($access)->timeout(5)
                ->post("https://fcm.googleapis.com/v1/projects/{$account['project_id']}/messages:send", ['message' => [
                    'token' => $token, 'notification' => ['title' => 'HydroMate: prueba', 'body' => 'Las notificaciones de alertas llegan a este teléfono.'],
                    'android' => ['notification' => ['channel_id' => 'alerts']]]]);
            $response->successful() ? $sent++ : $failed++;
        }
        return [$sent, $failed];
    }

    /** OAuth2 access token from a JWT signed with the service account key (RS256), cached ~50 min. */
    private function accessToken(array $account): string
    {
        return Cache::remember('fcm-access-token:'.sha1($account['client_email']), 3000, function () use ($account) {
            $now = time();
            $b64 = fn (string $s) => rtrim(strtr(base64_encode($s), '+/', '-_'), '=');
            $unsigned = $b64(json_encode(['alg' => 'RS256', 'typ' => 'JWT'])).'.'.$b64(json_encode([
                'iss' => $account['client_email'], 'scope' => 'https://www.googleapis.com/auth/firebase.messaging',
                'aud' => 'https://oauth2.googleapis.com/token', 'iat' => $now, 'exp' => $now + 3600]));
            if (! openssl_sign($unsigned, $signature, $account['private_key'], OPENSSL_ALGO_SHA256)) {
                throw new \RuntimeException('No se pudo firmar con la cuenta de servicio de Firebase.');
            }
            $response = Http::asForm()->timeout(5)->post('https://oauth2.googleapis.com/token', [
                'grant_type' => 'urn:ietf:params:oauth:grant-type:jwt-bearer', 'assertion' => $unsigned.'.'.$b64($signature)]);
            $token = $response->json('access_token');
            if (! $response->successful() || ! is_string($token)) {
                throw new \RuntimeException('Google rechazó la cuenta de servicio ('.$response->status().').');
            }
            return $token;
        });
    }
}
