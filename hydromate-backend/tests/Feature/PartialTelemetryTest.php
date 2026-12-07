<?php

namespace Tests\Feature;

use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class PartialTelemetryTest extends TestCase
{
    use RefreshDatabase {
        refreshDatabase as private refreshIsolated;
    }

    public function refreshDatabase(): void
    {
        if (config('database.default') !== 'sqlite' || config('database.connections.sqlite.database') !== ':memory:') {
            throw new \RuntimeException('Tests require isolated SQLite memory.');
        }
        $this->refreshIsolated();
    }

    protected function setUp(): void
    {
        parent::setUp();
        $this->actingAsMember(['hydromate-01']);
    }

    private function payload(): array
    {
        return ['message_version' => 3, 'device_id' => 'hydromate-01', 'sequence' => 1,
            'temperature_c' => 24.3, 'light_lux' => 120.5, 'water_present' => false,
            'ph' => 6.2, 'tds_ppm' => null, 'ec_us_cm' => null, 'captured_at' => null,
            'sources' => ['temperature_c' => 'real', 'light_lux' => 'real', 'water_present' => 'real',
                'ph' => 'real', 'tds_ppm' => 'unavailable', 'ec_us_cm' => 'unavailable']];
    }

    public function test_partial_sensors_and_disconnected_tds_are_preserved_as_null(): void
    {
        $p = $this->payload();
        $p['ph'] = null;
        $p['sources']['ph'] = 'invalid';
        $this->postJson('/api/measurements', $p)->assertCreated()->assertJsonPath('measurement.ph', null)
            ->assertJsonPath('measurement.tds_ppm', null)->assertJsonPath('measurement.water_present', false);
        $this->getJson('/api/measurements?device_id=hydromate-01&real_only=1')->assertOk()->assertJsonCount(1);
    }

    public function test_provenance_value_disagreement_and_non_json_types_are_rejected(): void
    {
        $base = $this->payload();
        $cases = [$base + ['light_pct' => 10], array_replace($base, ['temperature_c' => '24.3']),
            array_replace($base, ['temperature_c' => 24.333]),
            array_replace($base, ['water_present' => 0]), array_replace($base, ['tds_ppm' => 650]),
            array_replace($base, ['ph' => null]), array_replace($base, ['message_version' => '3'])];
        $missing = $base;
        unset($missing['ec_us_cm']);
        $cases[] = $missing;
        foreach ($cases as $p) {
            $this->postJson('/api/measurements', $p)->assertUnprocessable();
        }
        $this->assertDatabaseCount('measurements', 0);
    }

    public function test_ec_has_its_own_unit_and_is_not_invented_from_tds(): void
    {
        $p = $this->payload();
        $p['ec_us_cm'] = 1200.5;
        $p['sources']['ec_us_cm'] = 'real';
        $this->postJson('/api/measurements', $p)->assertCreated()->assertJsonPath('measurement.ec_us_cm', 1200.5)
            ->assertJsonPath('measurement.tds_ppm', null);
    }

    public function test_real_only_excludes_simulation_even_under_the_physical_device_id(): void
    {
        $p = $this->payload();
        $this->postJson('/api/measurements', $p)->assertCreated();
        $p['sequence'] = 2;
        $p['temperature_c'] = 25.0;
        $p['sources']['temperature_c'] = 'simulated';
        $this->postJson('/api/measurements', $p)->assertCreated();
        $this->getJson('/api/measurements?device_id=hydromate-01')->assertJsonCount(2);
        $this->getJson('/api/measurements?device_id=hydromate-01&real_only=1')->assertJsonCount(1)->assertJsonPath('0.sequence', 1);
        $this->getJson('/api/measurements/latest?device_id=hydromate-01&real_only=1')->assertJsonPath('sequence', 1);
        $this->getJson('/api/measurements?device_id=hydromate-01&sequence=1&limit=1')->assertJsonCount(1)->assertJsonPath('0.sequence', 1);
        $p = $this->payload();
        $p['sequence'] = 3;
        $p['reason'] = ['synthetic_test'];
        $this->postJson('/api/measurements', $p)->assertCreated();
        $this->getJson('/api/measurements?device_id=hydromate-01&real_only=1')->assertJsonCount(1)->assertJsonPath('0.sequence', 1);
    }

    public function test_status_distinguishes_no_data_recent_and_stale_without_claiming_socket_state(): void
    {
        $this->freezeTime();
        $this->getJson('/api/devices/hydromate-01/status')->assertOk()->assertJsonPath('state', 'no_data');
        $this->postJson('/api/measurements', $this->payload())->assertCreated();
        $this->getJson('/api/devices/hydromate-01/status')->assertJsonPath('state', 'recent')->assertJsonPath('last_sequence', 1);
        $this->travel(3)->minutes();
        $this->getJson('/api/devices/hydromate-01/status')->assertJsonPath('state', 'stale');
    }

    public function test_delayed_acquisition_is_stale_even_with_a_new_receipt_and_future_time_is_rejected(): void
    {
        $this->freezeTime();
        $p = $this->payload();
        $p['captured_at'] = now()->subMinutes(5)->format('Y-m-d\TH:i:s\Z');
        $this->postJson('/api/measurements', $p)->assertCreated();
        $this->getJson('/api/devices/hydromate-01/status')->assertJsonPath('state', 'stale');
        $p['sequence'] = 2;
        $p['captured_at'] = now()->addMinutes(5)->format('Y-m-d\TH:i:s\Z');
        $this->postJson('/api/measurements', $p)->assertUnprocessable();
        $this->assertDatabaseCount('measurements', 1);
    }

    public function test_actuator_state_is_optional_validated_and_round_trips_exactly(): void
    {
        $actuators = ['pump' => 'RUNNING', 'alarm' => false, 'dosing_enabled' => true, 'dosing_auto' => false,
            'dosing_phase' => 'IDLE', 'dosing_channel' => 'NONE', 'dosing_block' => 'PH_NOT_CALIBRATED',
            'dosing_fault' => 'NONE', 'pending_b' => false, 'pulses_today' => [0, 0, 1, 0],
            'ph_calibration' => 'default', 'tds_calibration' => 'current'];
        $p = $this->payload() + ['actuators' => $actuators];
        $this->postJson('/api/measurements', $p)->assertCreated()->assertJsonPath('measurement.actuators', $actuators);
        // The bridge compares every sent field after a 409, so the stored object must be identical.
        $this->getJson('/api/measurements?device_id=hydromate-01&sequence=1')->assertOk()
            ->assertJsonPath('0.actuators', $actuators);
        $p2 = $this->payload();
        $p2['sequence'] = 2;
        $this->postJson('/api/measurements', $p2)->assertCreated()->assertJsonPath('measurement.actuators', null);

        $bad = [array_replace($actuators, ['dosing_fault' => 'MAYBE']), array_replace($actuators, ['alarm' => 0]),
            array_replace($actuators, ['pulses_today' => [0, 0, 0]]), $actuators + ['valve_open_ms' => 100]];
        foreach ($bad as $i => $a) {
            $q = $this->payload() + ['actuators' => $a];
            $q['sequence'] = 10 + $i;
            $this->postJson('/api/measurements', $q)->assertUnprocessable();
        }
        $v2 = ['message_version' => 2, 'device_id' => 'hydromate-01', 'sequence' => 20, 'temperature_c' => 24.3,
            'light_lux' => 120.5, 'water_present' => true, 'ph' => 6.2, 'tds_ppm' => 650,
            'sources' => ['temperature_c' => 'real', 'light_lux' => 'real', 'water_present' => 'real',
                'ph' => 'real', 'tds_ppm' => 'simulated'], 'actuators' => $actuators];
        $this->postJson('/api/measurements', $v2)->assertUnprocessable()->assertJsonValidationErrors('actuators');
        $this->assertDatabaseCount('measurements', 2);
    }

    public function test_replayed_offline_samples_do_not_replace_the_latest_reading(): void
    {
        $now = now()->startOfSecond();
        $fresh = array_replace($this->payload(), ['sequence' => 300, 'captured_at' => $now->format('Y-m-d\TH:i:s\Z')]);
        $this->postJson('/api/measurements', $fresh)->assertCreated();
        // Queue replay after a 3 h outage arrives later, with older acquisition times.
        foreach ([101, 102] as $i => $sequence) {
            $old = array_replace($this->payload(), ['sequence' => $sequence,
                'captured_at' => $now->copy()->subHours(3)->addMinutes(5 * $i)->format('Y-m-d\TH:i:s\Z')]);
            $this->postJson('/api/measurements', $old)->assertCreated();
        }
        $this->getJson('/api/measurements/latest?device_id=hydromate-01')->assertOk()->assertJsonPath('sequence', 300);
        $this->assertSame([300, 102, 101], array_column(
            $this->getJson('/api/measurements?device_id=hydromate-01')->assertOk()->json(), 'sequence'));
        $this->getJson('/api/devices/hydromate-01/status')->assertOk()->assertJsonPath('last_sequence', 300);
    }
}
