<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\CropProfile;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

/** D87: base profiles (read-only), own profiles (edit, duplicate, delete) and public ones (clone only). */
class CropProfileController extends Controller
{
    public function index(Request $request): JsonResponse
    {
        $user = $request->user();
        $items = CropProfile::with('owner')->where(fn ($q) => $q->whereNull('user_id')->orWhere('user_id', $user->id)->orWhere('is_public', true))
            ->orderByRaw('CASE WHEN user_id IS NULL THEN 0 WHEN user_id = ? THEN 1 ELSE 2 END', [$user->id])->orderBy('name')
            ->limit(200)->get();
        return response()->json($items->map(fn (CropProfile $p) => $p->toApi($user))->values());
    }

    public function store(Request $request): JsonResponse
    {
        $profile = CropProfile::create($this->validated($request) + ['user_id' => $request->user()->id]);
        return response()->json($profile->toApi($request->user()), 201);
    }

    public function update(Request $request, int $id): JsonResponse
    {
        $profile = $this->own($request, $id);
        $profile->update($this->validated($request));
        return response()->json($profile->fresh()->toApi($request->user()));
    }

    public function destroy(Request $request, int $id): JsonResponse
    {
        $this->own($request, $id)->delete();
        return response()->json(['deleted' => true]);
    }

    /** Duplicate an own profile or clone a base/public one: the copy is private and the original never changes. */
    public function clone(Request $request, int $id): JsonResponse
    {
        $source = CropProfile::find($id);
        if (! $source || ! $source->visibleTo($request->user())) {
            return response()->json(['message' => 'Perfil no encontrado.'], 404);
        }
        $copy = $source->replicate(['is_public']);
        $copy->fill(['user_id' => $request->user()->id, 'is_public' => false, 'cloned_from_id' => $source->id,
            'name' => mb_substr(($request->input('name') ?: $source->name.' (copia)'), 0, 64)])->save();
        return response()->json($copy->toApi($request->user()), 201);
    }

    private function own(Request $request, int $id): CropProfile
    {
        $profile = CropProfile::find($id);
        abort_if(! $profile || ! $profile->visibleTo($request->user()), 404, 'Perfil no encontrado.');
        abort_if($profile->user_id !== $request->user()->id, 403, 'Solo puedes cambiar tus perfiles. Clónalo para tener tu copia.');
        return $profile;
    }

    private function validated(Request $request): array
    {
        return $request->validate([
            'name' => ['required', 'string', 'max:64'], 'crop' => ['required', 'string', 'max:64'],
            'notes' => ['nullable', 'string', 'max:1000'], 'source' => ['nullable', 'string', 'max:1000'],
            'ph_min' => ['required', 'numeric', 'between:0,14'], 'ph_max' => ['required', 'numeric', 'between:0,14', 'gt:ph_min'],
            'tds_min' => ['required', 'numeric', 'between:0,5000'], 'tds_max' => ['required', 'numeric', 'between:0,5000', 'gt:tds_min'],
            'water_temp_min' => ['required', 'numeric', 'between:0,50'],
            'water_temp_max' => ['required', 'numeric', 'between:0,50', 'gt:water_temp_min'],
            'dli_min' => ['nullable', 'numeric', 'between:0,80'], 'dli_max' => ['nullable', 'numeric', 'between:0,80'],
            'light_hours' => ['nullable', 'integer', 'between:0,24'], 'is_public' => ['sometimes', 'boolean'],
        ]);
    }
}
