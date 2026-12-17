<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

// D87 (17/12/2026): per-tower limits, alerts, crop profiles and phone push tokens. Additive only:
// no existing table or column changes, so the current API keeps working during the rollout.
return new class extends Migration
{
    public function up(): void
    {
        Schema::create('crop_profiles', function (Blueprint $table) {
            $table->id();
            // null owner = base profile shipped with HydroMate (read-only for everyone).
            $table->foreignId('user_id')->nullable()->constrained('users')->cascadeOnDelete();
            $table->string('name', 64);
            $table->string('crop', 64);
            $table->text('notes')->nullable();
            $table->float('ph_min');
            $table->float('ph_max');
            $table->float('tds_min');
            $table->float('tds_max');
            $table->float('water_temp_min');
            $table->float('water_temp_max');
            $table->float('dli_min')->nullable();
            $table->float('dli_max')->nullable();
            $table->unsignedTinyInteger('light_hours')->nullable();
            $table->boolean('is_public')->default(false);
            $table->text('source')->nullable();
            $table->foreignId('cloned_from_id')->nullable()->constrained('crop_profiles')->nullOnDelete();
            $table->timestamps();
        });

        Schema::create('device_limits', function (Blueprint $table) {
            $table->id();
            $table->string('device_id', 64)->unique();
            $table->float('ph_min');
            $table->float('ph_max');
            $table->float('tds_min');
            $table->float('tds_max');
            $table->float('water_temp_min');
            $table->float('water_temp_max');
            // Lux, optional: checked only during the daytime window (the lamp is off at night).
            $table->float('light_min')->nullable();
            $table->float('light_max')->nullable();
            $table->unsignedSmallInteger('offline_minutes')->default(10);
            $table->foreignId('crop_profile_id')->nullable()->constrained('crop_profiles')->nullOnDelete();
            $table->foreignId('updated_by')->nullable()->constrained('users')->nullOnDelete();
            $table->timestamps();
        });

        Schema::create('alerts', function (Blueprint $table) {
            $table->id();
            $table->string('device_id', 64);
            // out_of_range | sensor_invalid | low_level | dosing_fault | offline
            $table->string('type', 24);
            $table->string('variable', 24)->nullable();
            $table->float('value')->nullable();
            $table->float('limit_min')->nullable();
            $table->float('limit_max')->nullable();
            $table->string('detail', 64)->nullable();
            $table->string('status', 8)->default('open');
            $table->timestampTz('opened_at');
            $table->timestampTz('closed_at')->nullable();
            $table->timestampTz('notified_at')->nullable();
            $table->unsignedBigInteger('measurement_id')->nullable();
            $table->timestamps();
            $table->index(['device_id', 'status']);
            $table->index(['device_id', 'opened_at']);
        });

        Schema::create('push_tokens', function (Blueprint $table) {
            $table->id();
            $table->foreignId('user_id')->constrained('users')->cascadeOnDelete();
            // The Sanctum token that registered it: signing out removes the phone from push.
            $table->unsignedBigInteger('access_token_id')->nullable()->index();
            $table->string('token', 512)->unique();
            $table->string('platform', 16)->default('android');
            $table->timestamps();
        });

        $now = now();
        $base = [
            ['name' => 'Lechuga', 'crop' => 'lechuga', 'ph_min' => 5.5, 'ph_max' => 6.5, 'tds_min' => 560, 'tds_max' => 840,
                'water_temp_min' => 18, 'water_temp_max' => 24, 'dli_min' => 12, 'dli_max' => 17, 'light_hours' => 16,
                'notes' => 'Hoja: pH 5.5–6.0 ideal, CE 1.1–1.7 mS/cm. Calor y cambios bruscos de temperatura la espigan.',
                'source' => 'University of Kentucky CCD-CP-63 «Hydroponic Lettuce» (pH 5.5–6.0, DLI 12–17, 18–24 °C); Cornell CEA, GPN oct. 2016 «Leafy Greens» (DLI 17, CE ~1.5); UF/IFAS AE610 (CE 1.2 sin pérdida). TDS = CE × 500.'],
            ['name' => 'Albahaca', 'crop' => 'albahaca', 'ph_min' => 5.5, 'ph_max' => 6.5, 'tds_min' => 500, 'tds_max' => 800,
                'water_temp_min' => 18, 'water_temp_max' => 24, 'dli_min' => 12, 'dli_max' => 17, 'light_hours' => 16,
                'notes' => 'Pide mucha luz (DLI mínimo 12). La CE tolera un rango amplio.',
                'source' => 'Johnny\'s Selected Seeds «Hydroponic Container Basil Guide» (pH 5.8–6.2, CE 1.0–1.4, 18–21 °C, DLI ≥ 12); Greenhouse Grower «Managing EC for Hydroponic Basil» (crecimiento similar con CE 0.5–4); Ohio State (pH 5.5–6.5). TDS = CE × 500.'],
            ['name' => 'Fresa', 'crop' => 'fresa', 'ph_min' => 5.5, 'ph_max' => 6.2, 'tds_min' => 400, 'tds_max' => 650,
                'water_temp_min' => 16, 'water_temp_max' => 21, 'dli_min' => null, 'dli_max' => null, 'light_hours' => 12,
                'notes' => 'Solución diluida (CE ~1.0). Raíz fresca: ~17–20 °C. No hay DLI establecido.',
                'source' => 'University of Arizona CEAC «Hydroponic Strawberry Information» (pH 5.5–6.0, CE ~1.0 y lavar sobre 1.2, corona ~18 °C, DLI mínimo no establecido); Ohio State CEBPI Fertigation (CE ≤ 1.0). TDS = CE × 500.'],
        ];
        foreach ($base as $profile) {
            DB::table('crop_profiles')->insert($profile + ['user_id' => null, 'is_public' => true, 'created_at' => $now, 'updated_at' => $now]);
        }
    }

    public function down(): void
    {
        Schema::dropIfExists('push_tokens');
        Schema::dropIfExists('alerts');
        Schema::dropIfExists('device_limits');
        Schema::dropIfExists('crop_profiles');
    }
};
