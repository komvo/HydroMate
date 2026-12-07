<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsToMany;

class Device extends Model
{
    public const ROLES = ['owner', 'operator', 'viewer'];

    /** MQTT usernames of the static password file; a tower can never take one of these ids. */
    public const RESERVED_IDS = ['hydromate-bridge', 'hydromate-device'];

    protected $fillable = ['device_id', 'name', 'secret_hash', 'pop_hash', 'mqtt_password_hash', 'announced_at'];

    protected $hidden = ['secret_hash', 'pop_hash', 'mqtt_password_hash'];

    protected function casts(): array
    {
        return ['announced_at' => 'datetime'];
    }

    public function users(): BelongsToMany
    {
        return $this->belongsToMany(User::class)->withPivot('role')->withTimestamps();
    }
}
