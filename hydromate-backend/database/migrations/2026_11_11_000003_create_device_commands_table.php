<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

// H-13 / D83: remote commands (hm-control-1) and the answer the ESP32 gave to each one.
return new class extends Migration
{
    public function up(): void
    {
        Schema::create('device_commands', function (Blueprint $table) {
            $table->uuid('id')->primary();
            $table->string('device_id', 64)->index();
            $table->foreignId('user_id')->constrained('users')->cascadeOnDelete();
            $table->string('action', 32);
            $table->json('params');
            // pending → sent → accepted | rejected. Read-time: expired (never sent) or
            // unconfirmed (sent, no answer before expiry: check telemetry for the real state).
            $table->string('status', 16)->default('pending');
            $table->string('reason', 32)->nullable();
            $table->json('result')->nullable();
            $table->timestampTz('expires_at');
            $table->timestampTz('sent_at')->nullable();
            $table->timestampTz('answered_at')->nullable();
            $table->timestamps();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('device_commands');
    }
};
