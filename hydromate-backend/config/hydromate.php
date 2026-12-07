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
];
