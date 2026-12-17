<?php

return [
    // Shared secret of the MQTT bridge (header X-HydroMate-Bridge-Token). Never given to the app.
    // Empty is accepted only in local/testing environments; production fails closed.
    'bridge_token' => env('HYDROMATE_BRIDGE_TOKEN', ''),
    // Lifetime of app tokens issued by POST /api/auth/login.
    'token_days' => min(365, max(1, (int) env('HYDROMATE_TOKEN_DAYS', 30))),
    // Commit the image was built from (Dockerfile ARG GIT_SHA). GET /api/version shows it so the
    // automatic update can confirm the server runs the new version.
    'commit' => env('HYDROMATE_COMMIT', 'desconocido'),
    // D87: light limits are checked only between these local hours (the lamp and the sun are off at night).
    'light_check_hours' => [(int) env('HYDROMATE_LIGHT_CHECK_FROM', 8), (int) env('HYDROMATE_LIGHT_CHECK_TO', 18)],
    'local_timezone' => env('HYDROMATE_LOCAL_TIMEZONE', 'America/Mexico_City'),
    // A sample captured longer ago than this (offline queue replay) does not open or close alerts.
    'alert_fresh_minutes' => 15,
    // A condition that clears and comes back within this window reopens the same alert, without a new push.
    'alert_reopen_minutes' => 10,
    // D87: Firebase service account JSON, base64, from the private .env only. Empty = push disabled.
    'fcm_service_account_b64' => env('HYDROMATE_FCM_SERVICE_ACCOUNT_B64', ''),
];
