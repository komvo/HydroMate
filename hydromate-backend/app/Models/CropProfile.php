<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;

/** D87: crop ranges. user_id null = base profile; is_public lets other accounts see and clone it. */
class CropProfile extends Model
{
    public const RANGE_FIELDS = ['ph_min', 'ph_max', 'tds_min', 'tds_max', 'water_temp_min', 'water_temp_max',
        'dli_min', 'dli_max', 'light_hours'];

    protected $fillable = ['user_id', 'name', 'crop', 'notes', 'ph_min', 'ph_max', 'tds_min', 'tds_max',
        'water_temp_min', 'water_temp_max', 'dli_min', 'dli_max', 'light_hours', 'is_public', 'source', 'cloned_from_id'];

    protected $casts = ['ph_min' => 'float', 'ph_max' => 'float', 'tds_min' => 'float', 'tds_max' => 'float',
        'water_temp_min' => 'float', 'water_temp_max' => 'float', 'dli_min' => 'float', 'dli_max' => 'float',
        'light_hours' => 'integer', 'is_public' => 'boolean', 'user_id' => 'integer', 'cloned_from_id' => 'integer'];

    public function owner()
    {
        return $this->belongsTo(User::class, 'user_id');
    }

    public function visibleTo(User $user): bool
    {
        return $this->user_id === null || $this->user_id === $user->id || $this->is_public;
    }

    public function toApi(User $viewer): array
    {
        return ['id' => $this->id, 'name' => $this->name, 'crop' => $this->crop, 'notes' => $this->notes,
            'ph_min' => $this->ph_min, 'ph_max' => $this->ph_max, 'tds_min' => $this->tds_min, 'tds_max' => $this->tds_max,
            'water_temp_min' => $this->water_temp_min, 'water_temp_max' => $this->water_temp_max,
            'dli_min' => $this->dli_min, 'dli_max' => $this->dli_max, 'light_hours' => $this->light_hours,
            'source' => $this->source, 'is_public' => $this->is_public, 'cloned_from_id' => $this->cloned_from_id,
            'kind' => $this->user_id === null ? 'base' : ($this->user_id === $viewer->id ? 'mine' : 'public'),
            'author' => $this->user_id === null ? 'HydroMate' : ($this->user_id === $viewer->id ? 'Tú' : ($this->owner?->name ?? 'Otro usuario')),
            'updated_at' => $this->updated_at];
    }
}
