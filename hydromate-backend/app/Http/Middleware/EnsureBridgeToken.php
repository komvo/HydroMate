<?php

namespace App\Http\Middleware;

use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;

/** Routes only the MQTT bridge may call: telemetry ingestion and pending sample requests. */
class EnsureBridgeToken
{
    public function handle(Request $request, Closure $next): Response
    {
        $expected = (string) config('hydromate.bridge_token');
        if ($expected === '') {
            if (! app()->environment(['local', 'testing'])) {
                return response()->json(['message' => 'Token del bridge sin configurar.'], 503);
            }
            return $next($request);
        }
        $given = (string) $request->header('X-HydroMate-Bridge-Token', '');
        if (! hash_equals($expected, $given)) {
            return response()->json(['message' => 'Solo el bridge puede usar esta ruta.'], 403);
        }
        return $next($request);
    }
}
