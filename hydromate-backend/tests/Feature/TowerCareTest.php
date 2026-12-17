<?php

namespace Tests\Feature;

use App\Models\Alert;
use App\Models\Device;
use App\Models\PushToken;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Http;
use Laravel\Sanctum\Sanctum;
use Tests\TestCase;

/** D87: lamp control, limits, alerts, crop profiles, push tokens and estimated energy. */
class TowerCareTest extends TestCase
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
        config(['hydromate.fcm_service_account_b64' => '']);
        Http::preventStrayRequests();
    }

    private function member(string $role, string $device = 'hydromate-01'): User
    {
        $user = User::factory()->create();
        Device::firstOrCreate(['device_id' => $device], ['name' => 'Torre cocina'])->users()->attach($user->id, ['role' => $role]);
        return $user;
    }

    private int $sequence = 1;

    private function sample(array $values = [], array $sources = [], ?array $actuators = null, ?string $captured = null): array
    {
        $p = array_replace(['message_version' => 3, 'device_id' => 'hydromate-01', 'sequence' => $this->sequence++,
            'temperature_c' => 21.0, 'light_lux' => 5000.0, 'water_present' => true, 'ph' => 6.0, 'tds_ppm' => 700.0,
            'ec_us_cm' => null, 'captured_at' => $captured ?? now()->utc()->format('Y-m-d\TH:i:s\Z'),
            'sources' => array_replace(['temperature_c' => 'real', 'light_lux' => 'real', 'water_present' => 'real',
                'ph' => 'real', 'tds_ppm' => 'real', 'ec_us_cm' => 'unavailable'], $sources)], $values);
        if ($actuators !== null) {
            $p['actuators'] = array_replace(['pump' => 'RUNNING', 'alarm' => false, 'dosing_enabled' => true, 'dosing_auto' => true,
                'dosing_phase' => 'IDLE', 'dosing_channel' => 'NONE', 'dosing_block' => 'NONE', 'dosing_fault' => 'NONE',
                'pending_b' => false, 'pulses_today' => [0, 0, 0, 0], 'ph_calibration' => 'current', 'tds_calibration' => 'current'], $actuators);
        }
        return $p;
    }

    private function store(array $payload): void
    {
        $this->postJson('/api/measurements', $payload)->assertCreated();
    }

    private function openAlerts(): array
    {
        return Alert::where('status', 'open')->orderBy('id')->get()->map(fn ($a) => $a->type.':'.$a->variable)->all();
    }

    // ---- 1. Lamp control -------------------------------------------------------------

    public function test_light_command_is_validated_relayed_and_its_confirmed_state_is_kept(): void
    {
        Sanctum::actingAs($this->member('operator'), ['app']);
        $this->getJson('/api/devices/hydromate-01/lights')->assertOk()->assertJsonPath('light_mode', null);
        $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'light', 'mode' => 'blink'])->assertUnprocessable();
        $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'light'])->assertUnprocessable();
        $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'pump_resume', 'mode' => 'on'])->assertUnprocessable();
        $id = $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'light', 'mode' => 'on'])
            ->assertStatus(202)->assertJsonPath('params.mode', 'on')->json('id');
        $this->assertSame(['mode' => 'on'], $this->getJson('/api/internal/commands')->json('0.params'));
        $this->postJson("/api/internal/commands/$id/sent")->assertOk();
        $this->postJson("/api/internal/commands/$id/result", ['v' => 'hm-control-1', 'id' => $id, 'device_id' => 'hydromate-01',
            'status' => 'accepted', 'reason' => 'APPLIED', 'pump' => 'RUNNING', 'dosing_phase' => 'IDLE', 'dosing_channel' => 'NONE',
            'dosing_auto' => true, 'dosing_fault' => 'NONE', 'light' => 'FORCED_ON', 'light_on' => true, 'light_mode' => 'ON'])->assertOk();
        $this->getJson("/api/commands/$id")->assertJsonPath('result.light', 'FORCED_ON')->assertJsonPath('result.light_on', true);
        $this->getJson('/api/devices/hydromate-01/lights')->assertOk()->assertJsonPath('light_mode', 'ON')
            ->assertJsonPath('light_on', true)->assertJsonPath('light', 'FORCED_ON')->assertJsonPath('command_id', $id);
        // Bad lamp vocabulary from the device is refused.
        $id2 = $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'light', 'mode' => 'auto'])->json('id');
        $this->postJson("/api/internal/commands/$id2/result", ['v' => 'hm-control-1', 'id' => $id2, 'device_id' => 'hydromate-01',
            'status' => 'accepted', 'reason' => 'APPLIED', 'light_mode' => 'MAYBE'])->assertUnprocessable();
    }

    public function test_viewer_cannot_switch_the_lamp_and_strangers_do_not_see_it(): void
    {
        Sanctum::actingAs($this->member('viewer'), ['app']);
        $this->postJson('/api/devices/hydromate-01/commands', ['action' => 'light', 'mode' => 'off'])->assertForbidden();
        $this->getJson('/api/devices/hydromate-01/lights')->assertOk();
        Sanctum::actingAs(User::factory()->create(), ['app']);
        $this->getJson('/api/devices/hydromate-01/lights')->assertNotFound();
    }

    // ---- 2. Limits and alerts ---------------------------------------------------------

    public function test_limits_have_defaults_and_only_owner_or_operator_change_them(): void
    {
        $viewer = $this->member('viewer');
        Sanctum::actingAs($viewer, ['app']);
        $this->getJson('/api/devices/hydromate-01/limits')->assertOk()->assertJsonPath('is_default', true)
            ->assertJsonPath('ph_min', 5.5)->assertJsonPath('offline_minutes', 10);
        $limits = ['ph_min' => 5.8, 'ph_max' => 6.2, 'tds_min' => 600, 'tds_max' => 800, 'water_temp_min' => 18,
            'water_temp_max' => 22, 'light_min' => null, 'light_max' => null, 'offline_minutes' => 5];
        $this->putJson('/api/devices/hydromate-01/limits', $limits)->assertForbidden();
        Sanctum::actingAs($this->member('operator'), ['app']);
        $this->putJson('/api/devices/hydromate-01/limits', array_replace($limits, ['ph_max' => 5.0]))->assertUnprocessable();
        $this->putJson('/api/devices/hydromate-01/limits', array_replace($limits, ['light_min' => 900, 'light_max' => 100]))->assertUnprocessable();
        $this->putJson('/api/devices/hydromate-01/limits', $limits)->assertOk()->assertJsonPath('ph_max', 6.2)
            ->assertJsonPath('is_default', false)->assertJsonPath('offline_minutes', 5);
        Sanctum::actingAs(User::factory()->create(), ['app']);
        $this->getJson('/api/devices/hydromate-01/limits')->assertNotFound();
        $this->putJson('/api/devices/hydromate-01/limits', $limits)->assertNotFound();
    }

    public function test_out_of_range_opens_one_alert_and_closes_when_back(): void
    {
        $this->member('owner');
        $this->store($this->sample(['ph' => 7.4]));
        $this->store($this->sample(['ph' => 7.6]));
        $this->assertSame(['out_of_range:ph'], $this->openAlerts());
        $alert = Alert::first();
        $this->assertEqualsWithDelta(7.6, $alert->value, 0.001);
        $this->assertSame(5.5, $alert->limit_min);
        $this->store($this->sample(['ph' => 6.1]));
        $this->assertSame([], $this->openAlerts());
        $this->assertNotNull(Alert::first()->closed_at);
        // Back out of range within the reopen window: same alert, no duplicate.
        $this->store($this->sample(['ph' => 7.5]));
        $this->assertSame(1, Alert::count());
        $this->assertSame(['out_of_range:ph'], $this->openAlerts());
    }

    public function test_invalid_sensor_low_level_and_dosing_fault_alert(): void
    {
        $this->member('owner');
        $this->store($this->sample(['tds_ppm' => null], ['tds_ppm' => 'invalid'],
            ['pump' => 'BLOCKED_LOW_LEVEL', 'dosing_fault' => 'WRONG_DIRECTION']));
        $this->assertEqualsCanonicalizing(['sensor_invalid:tds_ppm', 'low_level:', 'dosing_fault:'], $this->openAlerts());
        $this->assertSame('WRONG_DIRECTION', Alert::where('type', 'dosing_fault')->first()->detail);
        // CYCLE_OFF is the normal rest of the 2/1 min cycle, never an alert.
        $this->store($this->sample([], [], ['pump' => 'CYCLE_OFF']));
        $this->assertSame([], $this->openAlerts());
    }

    public function test_test_data_replays_and_simulated_values_do_not_alert(): void
    {
        $this->member('owner');
        $this->store($this->sample(['device_id' => 'test-api-1', 'ph' => 9.0]));
        $this->store($this->sample(['ph' => 9.0], [], null, now()->subHour()->utc()->format('Y-m-d\TH:i:s\Z')));
        $this->store($this->sample(['tds_ppm' => 990], ['tds_ppm' => 'simulated']));
        $this->assertSame(0, Alert::count());
    }

    public function test_light_is_judged_only_in_the_daytime_window(): void
    {
        Sanctum::actingAs($this->member('owner'), ['app']);
        $this->putJson('/api/devices/hydromate-01/limits', ['ph_min' => 5.5, 'ph_max' => 6.5, 'tds_min' => 500, 'tds_max' => 900,
            'water_temp_min' => 18, 'water_temp_max' => 24, 'light_min' => 1000, 'light_max' => null])->assertOk();
        config(['hydromate.local_timezone' => 'UTC']);
        $this->travelTo(now()->utc()->setTime(23, 0));
        $this->store($this->sample(['light_lux' => 10]));
        $this->assertSame([], $this->openAlerts());
        $this->travelTo(now()->utc()->setTime(12, 0));
        $this->store($this->sample(['light_lux' => 10]));
        $this->assertSame(['out_of_range:light_lux'], $this->openAlerts());
    }

    public function test_offline_alert_opens_on_schedule_and_closes_when_the_tower_reports(): void
    {
        Sanctum::actingAs($this->member('viewer'), ['app']);
        $this->artisan('hydromate:check-offline')->assertSuccessful(); // never reported: nothing
        $this->assertSame(0, Alert::count());
        $this->store($this->sample());
        $this->travel(11)->minutes();
        $this->artisan('hydromate:check-offline')->assertSuccessful();
        $this->assertSame(['offline:'], $this->openAlerts());
        $this->getJson('/api/devices/hydromate-01/alerts')->assertOk()->assertJsonPath('open_count', 1)
            ->assertJsonPath('alerts.0.type', 'offline')->assertJsonPath('alerts.0.title', 'Torre sin conexión')
            ->assertJsonPath('alerts.0.status', 'open');
        $this->store($this->sample());
        $this->assertSame([], $this->openAlerts());
        $this->getJson('/api/devices/hydromate-01/alerts?status=closed')->assertOk()->assertJsonPath('alerts.0.status', 'closed');
        Sanctum::actingAs(User::factory()->create(), ['app']);
        $this->getJson('/api/devices/hydromate-01/alerts')->assertNotFound();
    }

    // ---- 3. Push ----------------------------------------------------------------------

    private function serviceAccount(): string
    {
        // Windows PHP builds need their openssl.cnf; Linux finds its own.
        $cnf = dirname(PHP_BINARY).'/extras/ssl/openssl.cnf';
        $options = ['private_key_bits' => 2048, 'private_key_type' => OPENSSL_KEYTYPE_RSA] + (is_file($cnf) ? ['config' => $cnf] : []);
        $key = openssl_pkey_new($options);
        if ($key === false) {
            $this->markTestSkipped('OpenSSL cannot create keys in this PHP build.');
        }
        openssl_pkey_export($key, $pem, null, is_file($cnf) ? ['config' => $cnf] : []);
        return base64_encode(json_encode(['type' => 'service_account', 'project_id' => 'hydromate-test',
            'client_email' => 'push@hydromate-test.iam.gserviceaccount.com', 'private_key' => $pem]));
    }

    public function test_new_alert_is_pushed_to_members_phones_and_dead_tokens_are_dropped(): void
    {
        config(['hydromate.fcm_service_account_b64' => $this->serviceAccount()]);
        Http::fake([
            'oauth2.googleapis.com/*' => Http::response(['access_token' => 'ya29.test', 'expires_in' => 3600]),
            'fcm.googleapis.com/*' => Http::sequence()->push(['name' => 'projects/x/messages/1'])
                ->push(['error' => ['status' => 'NOT_FOUND', 'details' => [['errorCode' => 'UNREGISTERED']]]], 404),
        ]);
        $owner = $this->member('owner');
        $viewer = $this->member('viewer');
        PushToken::create(['user_id' => $owner->id, 'token' => str_repeat('a', 40)]);
        PushToken::create(['user_id' => $viewer->id, 'token' => str_repeat('b', 40)]);
        PushToken::create(['user_id' => User::factory()->create()->id, 'token' => str_repeat('c', 40)]); // not a member
        $this->store($this->sample(['ph' => 8.0]));
        $this->store($this->sample(['ph' => 8.1])); // same alert: no second push
        Http::assertSentCount(3); // 1 OAuth + 2 member phones
        Http::assertSent(fn ($r) => str_contains($r->url(), 'projects/hydromate-test/messages:send')
            && $r['message']['notification']['title'] === 'Torre cocina: PH fuera de rango'
            && $r['message']['data']['type'] === 'out_of_range' && $r['message']['android']['notification']['channel_id'] === 'alerts');
        $this->assertNotNull(Alert::first()->notified_at);
        $this->assertSame(2, PushToken::count());
    }

    public function test_without_firebase_alerts_still_work_and_tokens_register_and_leave_on_logout(): void
    {
        $user = $this->member('owner');
        $plain = $user->createToken('phone', ['app'])->plainTextToken;
        $this->withToken($plain)->postJson('/api/push-tokens', ['token' => 'bad token!'])->assertUnprocessable();
        $this->withToken($plain)->postJson('/api/push-tokens', ['token' => str_repeat('x', 30).':APA91'])->assertOk()
            ->assertJsonPath('server_push_enabled', false);
        $this->assertSame(1, PushToken::count());
        $this->store($this->sample(['ph' => 8.0]));
        $this->assertSame(['out_of_range:ph'], $this->openAlerts());
        $this->assertNull(Alert::first()->notified_at);
        $this->withToken($plain)->postJson('/api/auth/logout')->assertOk();
        $this->assertSame(0, PushToken::count());
    }

    // ---- 4. Crop profiles -------------------------------------------------------------

    private function profileBody(array $over = []): array
    {
        return array_replace(['name' => 'Lechuga de invierno', 'crop' => 'lechuga', 'ph_min' => 5.6, 'ph_max' => 6.2,
            'tds_min' => 600, 'tds_max' => 850, 'water_temp_min' => 16, 'water_temp_max' => 22, 'is_public' => false], $over);
    }

    public function test_base_profiles_are_listed_read_only_and_own_profiles_are_editable(): void
    {
        $user = $this->member('owner');
        Sanctum::actingAs($user, ['app']);
        $list = $this->getJson('/api/crop-profiles')->assertOk()->json();
        $this->assertSame(['Albahaca', 'Fresa', 'Lechuga'], collect($list)->where('kind', 'base')->pluck('name')->sort()->values()->all());
        $this->assertNotEmpty($list[0]['source']);
        $base = collect($list)->firstWhere('name', 'Lechuga');
        $this->putJson("/api/crop-profiles/{$base['id']}", $this->profileBody())->assertForbidden();
        $this->deleteJson("/api/crop-profiles/{$base['id']}")->assertForbidden();
        $this->postJson('/api/crop-profiles', $this->profileBody(['ph_max' => 5.0]))->assertUnprocessable();
        $mine = $this->postJson('/api/crop-profiles', $this->profileBody())->assertCreated()->assertJsonPath('kind', 'mine')->json('id');
        $this->putJson("/api/crop-profiles/$mine", $this->profileBody(['name' => 'Lechuga 2']))->assertOk()->assertJsonPath('name', 'Lechuga 2');
        $copy = $this->postJson("/api/crop-profiles/$mine/clone")->assertCreated()->assertJsonPath('name', 'Lechuga 2 (copia)')
            ->assertJsonPath('cloned_from_id', $mine)->json('id');
        $this->deleteJson("/api/crop-profiles/$copy")->assertOk();
        $this->postJson("/api/crop-profiles/{$base['id']}/clone")->assertCreated()->assertJsonPath('kind', 'mine');
        $this->getJson('/api/crop-profiles')->assertJsonPath('0.name', 'Albahaca');
        $this->assertSame(5.5, \App\Models\CropProfile::find($base['id'])->ph_min);
    }

    public function test_public_profiles_can_be_cloned_by_others_but_never_changed(): void
    {
        $author = User::factory()->create(['name' => 'Ana']);
        Sanctum::actingAs($author, ['app']);
        $public = $this->postJson('/api/crop-profiles', $this->profileBody(['name' => 'Fresa Ana', 'is_public' => true]))->json('id');
        $private = $this->postJson('/api/crop-profiles', $this->profileBody(['name' => 'Secreto']))->json('id');
        $other = $this->member('owner');
        Sanctum::actingAs($other, ['app']);
        $names = collect($this->getJson('/api/crop-profiles')->json());
        $this->assertSame('Ana', $names->firstWhere('id', $public)['author']);
        $this->assertNull($names->firstWhere('id', $private));
        $this->putJson("/api/crop-profiles/$public", $this->profileBody(['ph_min' => 4]))->assertForbidden();
        $this->postJson("/api/crop-profiles/$private/clone")->assertNotFound();
        $clone = $this->postJson("/api/crop-profiles/$public/clone", ['name' => 'Mi fresa'])->assertCreated()
            ->assertJsonPath('is_public', false)->json('id');
        $this->putJson("/api/crop-profiles/$clone", $this->profileBody(['ph_min' => 5.0]))->assertOk();
        $this->assertSame(5.6, \App\Models\CropProfile::find($public)->ph_min);
        // Activating applies the ranges to the tower limits.
        $this->postJson('/api/devices/hydromate-01/crop-profile', ['profile_id' => $private])->assertNotFound();
        $this->postJson('/api/devices/hydromate-01/crop-profile', ['profile_id' => $clone])->assertOk()
            ->assertJsonPath('ph_min', 5)->assertJsonPath('crop_profile.id', $clone)
            ->assertJsonPath('firmware_targets_unchanged', true);
        $this->getJson('/api/devices/hydromate-01/limits')->assertJsonPath('tds_max', 850)->assertJsonPath('crop_profile.id', $clone);
        Sanctum::actingAs($this->member('viewer'), ['app']);
        $this->postJson('/api/devices/hydromate-01/crop-profile', ['profile_id' => $clone])->assertForbidden();
    }

    // ---- 6. Estimated energy ----------------------------------------------------------

    public function test_energy_is_estimated_from_pump_running_time(): void
    {
        Sanctum::actingAs($this->member('viewer'), ['app']);
        config(['hydromate.local_timezone' => 'UTC']);
        $this->travelTo(now()->utc()->setTime(12, 0));
        $start = now()->utc()->subMinutes(15);
        // 4 samples 30 s apart while RUNNING (90 s counted), then CYCLE_OFF, then a 10 min gap (not counted).
        foreach ([[0, 'RUNNING'], [30, 'RUNNING'], [60, 'RUNNING'], [90, 'CYCLE_OFF'], [120, 'RUNNING'], [720, 'RUNNING']] as [$s, $pump]) {
            $this->store($this->sample([], [], ['pump' => $pump], $start->copy()->addSeconds($s)->format('Y-m-d\TH:i:s\Z')));
        }
        $json = $this->getJson('/api/devices/hydromate-01/energy?days=1')->assertOk()->assertJsonPath('estimated', true)->json();
        $this->assertSame(1.5, $json['days'][0]['pump_minutes']);
        $this->assertSame(0.6, $json['total_wh']); // 90 s × 25 W
        $this->assertStringContainsString('Sin estimar', $json['lights']);
    }
}
