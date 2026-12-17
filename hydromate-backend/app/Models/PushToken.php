<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Model;

/** D87: Firebase Cloud Messaging registration token of one phone signed in to one account. */
class PushToken extends Model
{
    protected $fillable = ['user_id', 'access_token_id', 'token', 'platform'];

    protected $hidden = ['token'];
}
