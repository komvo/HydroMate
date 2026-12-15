<?php

use App\Http\Controllers\Api\AuthController;
use App\Http\Controllers\Api\DeviceCommandController;
use App\Http\Controllers\Api\DeviceProvisioningController;
use App\Http\Controllers\Api\MeasurementController;
use App\Http\Controllers\Api\SampleRequestController;
use App\Http\Middleware\EnsureBridgeToken;
use Illuminate\Support\Facades\Route;
use Laravel\Sanctum\Http\Middleware\CheckAbilities;

// Public: only the commit the server runs, for the automatic update check. No data.
Route::get('/version', fn () => response()->json(['commit' => config('hydromate.commit')]));

// H-12: sign-in for the app. No public sign-up: accounts are created with `php artisan hydromate:user`.
Route::post('/auth/login', [AuthController::class, 'login'])->middleware('throttle:login');
// D86: self-service accounts and towers that register themselves.
Route::post('/auth/register', [AuthController::class, 'register'])->middleware('throttle:register');
Route::post('/devices/announce', [DeviceProvisioningController::class, 'announce'])->middleware('throttle:announce');

// App routes: a Sanctum token with the "app" ability, then per-tower authorization in each controller.
Route::middleware(['auth:sanctum', CheckAbilities::class.':app'])->group(function () {
    Route::post('/auth/logout', [AuthController::class, 'logout']);
    Route::get('/me', [AuthController::class, 'me']);
    Route::post('/devices/claim', [DeviceProvisioningController::class, 'claim'])->middleware('throttle:claim');
    Route::delete('/devices/{deviceId}/membership', [DeviceProvisioningController::class, 'leave'])
        ->where('deviceId', '[A-Za-z0-9_-]{1,64}');

    Route::get('/measurements', [MeasurementController::class, 'index']);
    Route::get('/measurements/latest', [MeasurementController::class, 'latest']);
    Route::get('/devices/{deviceId}/status', [MeasurementController::class, 'status'])
        ->where('deviceId', '[A-Za-z0-9_-]{1,64}');

    Route::post('/devices/{deviceId}/measurement-requests', [SampleRequestController::class, 'create'])
        ->where('deviceId', '[A-Za-z0-9_-]{1,64}')->middleware('throttle:12,1');
    Route::get('/measurement-requests/{requestId}', [SampleRequestController::class, 'show'])->whereUuid('requestId');

    // H-13 / D83: remote control hm-control-1 (owner or operator; the ESP32 has the last word).
    Route::post('/devices/{deviceId}/commands', [DeviceCommandController::class, 'store'])
        ->where('deviceId', '[A-Za-z0-9_-]{1,64}')->middleware('throttle:12,1');
    Route::get('/commands/{commandId}', [DeviceCommandController::class, 'show'])->whereUuid('commandId');
});

// Bridge routes: shared service token, never a user token. Also blocked by the public proxy.
Route::middleware(EnsureBridgeToken::class)->group(function () {
    Route::post('/measurements', [MeasurementController::class, 'store']);
    Route::get('/internal/measurements', [MeasurementController::class, 'internalShow']);
    Route::get('/internal/measurement-requests', [SampleRequestController::class, 'pending']);
    Route::get('/internal/commands', [DeviceCommandController::class, 'pending']);
    Route::post('/internal/commands/{commandId}/sent', [DeviceCommandController::class, 'sent'])->whereUuid('commandId');
    Route::post('/internal/commands/{commandId}/result', [DeviceCommandController::class, 'result'])->whereUuid('commandId');
    // Mosquitto (same service token) merges these tower passwords into its password file.
    Route::get('/internal/mqtt/passwd', [DeviceProvisioningController::class, 'mqttPasswd']);
});
