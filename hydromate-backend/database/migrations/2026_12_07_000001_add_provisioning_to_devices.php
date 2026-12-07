<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

// D86: a tower registers itself (announce) and a user claims it with the code it shows over
// Bluetooth. Only hashes are stored; the tower keeps its secret and the user the code.
return new class extends Migration
{
    public function up(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->string('secret_hash')->nullable();         // tower identity (Hash of its random secret)
            $table->string('pop_hash')->nullable();            // Hash of sha256("device_id:code")
            $table->string('mqtt_password_hash')->nullable();  // mosquitto $7$ (PBKDF2-SHA512) line value
            $table->timestamp('announced_at')->nullable();
        });
    }

    public function down(): void
    {
        Schema::table('devices', function (Blueprint $table) {
            $table->dropColumn(['secret_hash', 'pop_hash', 'mqtt_password_hash', 'announced_at']);
        });
    }
};
