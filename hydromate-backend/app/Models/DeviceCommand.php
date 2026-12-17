<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Concerns\HasUuids;
use Illuminate\Database\Eloquent\Model;

class DeviceCommand extends Model
{
    use HasUuids;

    public const ACTIONS = ['pump_pause', 'pump_resume', 'dosing_auto', 'dose_pulse', 'light'];
    public const LIFETIME_SECONDS = 30;

    protected $fillable = ['device_id', 'user_id', 'action', 'params', 'status', 'reason', 'result',
        'expires_at', 'sent_at', 'answered_at'];

    protected $casts = [
        'params' => 'array',
        'result' => 'array',
        'expires_at' => 'immutable_datetime',
        'sent_at' => 'immutable_datetime',
        'answered_at' => 'immutable_datetime',
    ];

    /** Status as the app should read it, including the outcomes decided by time. */
    public function effectiveStatus(): string
    {
        if (in_array($this->status, ['pending', 'sent'], true) && $this->expires_at->isPast()) {
            return $this->status === 'sent' ? 'unconfirmed' : 'expired';
        }
        return $this->status;
    }

    public function toApi(): array
    {
        return ['id' => $this->id, 'device_id' => $this->device_id, 'action' => $this->action,
            'params' => $this->params, 'status' => $this->effectiveStatus(), 'reason' => $this->reason,
            'result' => $this->result, 'created_at' => $this->created_at, 'expires_at' => $this->expires_at,
            'sent_at' => $this->sent_at, 'answered_at' => $this->answered_at];
    }
}
