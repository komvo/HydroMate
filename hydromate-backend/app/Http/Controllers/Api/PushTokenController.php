<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\PushToken;
use App\Services\PushNotifier;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

/** D87: the phone registers its FCM token after sign-in and removes it before signing out. */
class PushTokenController extends Controller
{
    public function store(Request $request, PushNotifier $push): JsonResponse
    {
        $data = $request->validate(['token' => ['required', 'string', 'min:20', 'max:512', 'regex:/^[A-Za-z0-9_:\-]+$/'],
            'platform' => ['sometimes', 'in:android']]);
        // A token belongs to one phone: if another account had it, it moves to this one.
        PushToken::updateOrCreate(['token' => $data['token']], ['user_id' => $request->user()->id,
            'access_token_id' => $request->user()->currentAccessToken()?->id, 'platform' => 'android']);
        return response()->json(['registered' => true, 'server_push_enabled' => $push->enabled()]);
    }

    public function destroy(Request $request): JsonResponse
    {
        $data = $request->validate(['token' => ['required', 'string', 'max:512']]);
        $deleted = PushToken::where('token', $data['token'])->where('user_id', $request->user()->id)->delete();
        return response()->json(['deleted' => $deleted]);
    }
}
