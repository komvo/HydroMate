<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Laravel\Sanctum\Sanctum;
use Tests\TestCase;

/** H-13 / D83: app → API → bridge → ESP32 → bridge → API → app, with roles and expiry. */
class DeviceCommandTest extends TestCase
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
        Cache::flush();
    }

    private function member(string $role, string $device = 'hydromate-01'): User
    {
        $user = User::factory()->create();
        Device::firstOrCreate(['device_id' => $device], ['name' => $device])->users()->attach($user->id, ['role' => $role]);
        return $user;
    }

    private function answer(string $id, string $status, string $reason, array $extra = []): array
    {
        return array_replace(['v' => 'hm-control-1', 'id' => $id, 'device_id' => 'hydromate-01', 'status' => $status,
            'reason' => $reason, 'pump' => 'PAUSED', 'dosing_phase' => 'IDLE', 'dosing_channel' => 'NONE',
            'dosing_auto' => false, 'dosing_fault' => 'NONE'], $extra);
    }

    public function test_full_round_trip_pause_is_sent_answered_and_visible_to_the_app(): void
    {
        Sanctum::actingAs($this->member('operator'), ['app']);
        $id = $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'pump_pause', 'seconds' => 60])
            ->assertStatus(202)->assertJsonPath('status', 'pending')->assertJsonPath('params.seconds', 60)->json('id');
        // Bridge picks it up and publishes it.
        $pending = $this->getJson('/api/internal/commands')->assertOk()->json();
        $this->assertSame($id, $pending[0]['id']);
        $this->assertSame('pump_pause', $pending[0]['action']);
        $this->assertIsInt($pending[0]['expires_at']);
        $this->postJson("/api/internal/commands/$id/sent")->assertOk()->assertJsonPath('updated', 1);
        $this->getJson('/api/internal/commands')->assertOk()->assertExactJson([]);
        $this->getJson("/api/commands/$id")->assertOk()->assertJsonPath('status', 'sent');
        // ESP32 answer through the bridge.
        $this->postJson("/api/internal/commands/$id/result", $this->answer($id, 'accepted', 'APPLIED'))->assertOk();
        $this->getJson("/api/commands/$id")->assertOk()->assertJsonPath('status', 'accepted')
            ->assertJsonPath('reason', 'APPLIED')->assertJsonPath('result.pump', 'PAUSED');
        // A repeated answer does not overwrite the first one.
        $this->postJson("/api/internal/commands/$id/result", $this->answer($id, 'rejected', 'BUSY'))->assertOk()
            ->assertJsonPath('updated', 0);
        $this->getJson("/api/commands/$id")->assertJsonPath('status', 'accepted');
    }

    public function test_device_rejection_reason_reaches_the_app(): void
    {
        Sanctum::actingAs($this->member('owner'), ['app']);
        $id = $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'dose_pulse', 'channel' => 'A', 'ms' => 500])
            ->assertStatus(202)->json('id');
        $this->postJson("/api/internal/commands/$id/sent");
        $this->postJson("/api/internal/commands/$id/result", $this->answer($id, 'rejected', 'LOW_LEVEL', ['pump' => 'BLOCKED_LOW_LEVEL']))->assertOk();
        $this->getJson("/api/commands/$id")->assertJsonPath('status', 'rejected')->assertJsonPath('reason', 'LOW_LEVEL');
    }

    public function test_viewer_and_strangers_cannot_command_and_the_closed_vocabulary_is_enforced(): void
    {
        $viewer = $this->member('viewer');
        Sanctum::actingAs($viewer, ['app']);
        $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'pump_resume'])->assertForbidden();
        Sanctum::actingAs($this->member('owner', 'other-tower'), ['app']);
        $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'pump_resume'])->assertNotFound();
        Sanctum::actingAs($this->member('owner'), ['app']);
        foreach ([['action' => 'pump_on'], ['action' => 'dosing_reset'], ['action' => 'pump_pause', 'seconds' => 5],
                     ['action' => 'pump_pause', 'seconds' => 3600], ['action' => 'dose_pulse', 'channel' => 'A', 'ms' => 6000],
                     ['action' => 'dose_pulse', 'channel' => 'C', 'ms' => 500], ['action' => 'dosing_auto', 'enabled' => 1],
                     ['action' => 'pump_resume', 'seconds' => 60], ['action' => 'pump_resume', 'gpio' => 25]] as $body) {
            $this->postJson('/api/devices/hydromate-01/commands', $body)->assertUnprocessable();
        }
        $this->assertDatabaseCount('device_commands', 0);
        $this->postJson('/api/devices/hydromate-01/commands', [])->assertUnprocessable();
    }

    public function test_one_command_in_flight_and_time_decides_expired_or_unconfirmed(): void
    {
        $owner = $this->member('owner');
        Sanctum::actingAs($owner, ['app']);
        $first = $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'dosing_auto', 'enabled' => true])->json('id');
        $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'pump_resume'])->assertStatus(409);
        $this->postJson("/api/internal/commands/$first/sent");
        $this->travel(31)->seconds();
        $this->getJson("/api/commands/$first")->assertJsonPath('status', 'unconfirmed');
        $second = $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'pump_resume'])->assertStatus(202)->json('id');
        $this->travel(31)->seconds();
        $this->getJson("/api/commands/$second")->assertJsonPath('status', 'expired');
        $this->getJson('/api/internal/commands')->assertExactJson([]); // expired commands are never published
        // A late device answer is still recorded: it is the truth about what happened.
        $this->postJson("/api/internal/commands/$first/result", $this->answer($first, 'accepted', 'APPLIED'))->assertOk();
        $this->getJson("/api/commands/$first")->assertJsonPath('status', 'accepted');
    }

    public function test_answers_must_match_the_command_and_its_tower_and_come_from_the_bridge(): void
    {
        Sanctum::actingAs($this->member('owner'), ['app']);
        $id = $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'pump_resume'])->json('id');
        $wrongTower = $this->answer($id, 'accepted', 'APPLIED', ['device_id' => 'other-tower']);
        $this->postJson("/api/internal/commands/$id/result", $wrongTower)->assertNotFound();
        $this->postJson("/api/internal/commands/$id/result", $this->answer($id, 'accepted', 'applied; DROP'))->assertUnprocessable();
        $this->withHeader('X-HydroMate-Bridge-Token', 'wrong');
        $this->postJson("/api/internal/commands/$id/result", $this->answer($id, 'accepted', 'APPLIED'))->assertForbidden();
        $this->getJson('/api/internal/commands')->assertForbidden();
        $this->withHeader('X-HydroMate-Bridge-Token', self::BRIDGE_TOKEN);
        $this->getJson("/api/commands/$id")->assertJsonPath('status', 'pending');
    }

    public function test_a_stranger_cannot_read_someone_elses_command(): void
    {
        Sanctum::actingAs($this->member('owner'), ['app']);
        $id = $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'pump_resume'])->json('id');
        Sanctum::actingAs($this->member('owner', 'other-tower'), ['app']);
        $this->getJson("/api/commands/$id")->assertNotFound();
    }
}
