<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;

/** D87: ranges a tower is checked against. Without a saved row the defaults below apply. */
class DeviceLimit extends Model
{
    public const RANGES = ['ph' => ['ph_min', 'ph_max'], 'tds_ppm' => ['tds_min', 'tds_max'],
        'temperature_c' => ['water_temp_min', 'water_temp_max'], 'light_lux' => ['light_min', 'light_max']];

    /** Same as the base lettuce profile, close to the firmware's dosing targets (pH 6.0, 700 ppm). */
    public const DEFAULTS = ['ph_min' => 5.5, 'ph_max' => 6.5, 'tds_min' => 560, 'tds_max' => 840,
        'water_temp_min' => 18, 'water_temp_max' => 24, 'light_min' => null, 'light_max' => null,
        'offline_minutes' => 10, 'crop_profile_id' => null];

    protected $fillable = ['device_id', 'ph_min', 'ph_max', 'tds_min', 'tds_max', 'water_temp_min', 'water_temp_max',
        'light_min', 'light_max', 'offline_minutes', 'crop_profile_id', 'updated_by'];

    protected $casts = ['ph_min' => 'float', 'ph_max' => 'float', 'tds_min' => 'float', 'tds_max' => 'float',
        'water_temp_min' => 'float', 'water_temp_max' => 'float', 'light_min' => 'float', 'light_max' => 'float',
        'offline_minutes' => 'integer', 'crop_profile_id' => 'integer'];

    public static function for(string $deviceId): self
    {
        return static::firstWhere('device_id', $deviceId) ?? new static(['device_id' => $deviceId] + self::DEFAULTS);
    }

    public function profile()
    {
        return $this->belongsTo(CropProfile::class, 'crop_profile_id');
    }

    public function toApi(): array
    {
        $profile = $this->crop_profile_id ? CropProfile::find($this->crop_profile_id) : null;
        return ['device_id' => $this->device_id, 'ph_min' => $this->ph_min, 'ph_max' => $this->ph_max,
            'tds_min' => $this->tds_min, 'tds_max' => $this->tds_max,
            'water_temp_min' => $this->water_temp_min, 'water_temp_max' => $this->water_temp_max,
            'light_min' => $this->light_min, 'light_max' => $this->light_max,
            'offline_minutes' => $this->offline_minutes, 'is_default' => ! $this->exists,
            'crop_profile' => $profile ? ['id' => $profile->id, 'name' => $profile->name] : null,
            'light_check_hours' => config('hydromate.light_check_hours'),
            'updated_at' => $this->updated_at];
    }
}
