<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Tests\TestCase;

/** H-12: users, per-tower roles, app tokens and the separate bridge credential. */
class AuthorizationTest extends TestCase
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

    private function measurement(string $device, int $sequence): array
    {
        return ['message_version' => 3, 'device_id' => $device, 'sequence' => $sequence,
            'temperature_c' => 24.3, 'light_lux' => 120.5, 'water_present' => true,
            'ph' => 6.2, 'tds_ppm' => 700.0, 'ec_us_cm' => null, 'captured_at' => null,
            'sources' => ['temperature_c' => 'real', 'light_lux' => 'real', 'water_present' => 'real',
                'ph' => 'real', 'tds_ppm' => 'real', 'ec_us_cm' => 'unavailable']];
    }

    private function user(string $email, array $roles): User
    {
        $user = User::factory()->create(['email' => $email, 'password' => 'correct horse battery']);
        foreach ($roles as $deviceId => $role) {
            Device::firstOrCreate(['device_id' => $deviceId], ['name' => "Torre $deviceId"])
                ->users()->attach($user->id, ['role' => $role]);
        }
        return $user;
    }

    private function login(string $email, string $password = 'correct horse battery')
    {
        return $this->postJson('/api/auth/login', ['email' => $email, 'password' => $password, 'device_name' => 'Pixel 7']);
    }

    public function test_login_issues_an_expiring_app_token_and_lists_only_own_towers(): void
    {
        $this->user('ana@example.com', ['tower-a' => 'owner']);
        $this->user('beto@example.com', ['tower-b' => 'viewer']);
        $response = $this->login('ANA@example.com')->assertOk()
            ->assertJsonPath('user.email', 'ana@example.com')
            ->assertJsonPath('devices.0.device_id', 'tower-a')->assertJsonPath('devices.0.role', 'owner')
            ->assertJsonCount(1, 'devices')->assertHeader('Cache-Control', 'no-store, private');
        $this->assertNotNull($response->json('expires_at'));
        $this->assertStringNotContainsString('password', $response->getContent());
        $this->app['auth']->forgetGuards();
        $this->withToken($response->json('token'))->getJson('/api/me')->assertOk()->assertJsonCount(1, 'devices');
    }

    public function test_wrong_password_and_unknown_email_get_the_same_answer_and_are_rate_limited(): void
    {
        $this->user('ana@example.com', []);
        $wrong = $this->login('ana@example.com', 'nope')->assertUnauthorized()->json('message');
        $this->assertSame($wrong, $this->login('nadie@example.com')->assertUnauthorized()->json('message'));
        for ($i = 0; $i < 4; $i++) { // 5 attempts per email+IP per minute
            $this->login('ana@example.com', 'nope')->assertUnauthorized();
        }
        $this->login('ana@example.com')->assertStatus(429); // even the right password waits
    }

    public function test_requests_without_a_valid_token_are_rejected(): void
    {
        $this->user('ana@example.com', ['tower-a' => 'owner']);
        $this->postJson('/api/measurements', $this->measurement('tower-a', 1))->assertCreated();
        $this->getJson('/api/measurements?device_id=tower-a')->assertUnauthorized();
        $this->getJson('/api/devices/tower-a/status')->assertUnauthorized();
        $this->postJson('/api/devices/tower-a/measurement-requests', [])->assertUnauthorized();
        $this->withToken('1|not-a-real-token')->getJson('/api/me')->assertUnauthorized();
    }

    public function test_expired_revoked_and_wrong_ability_tokens_do_not_work(): void
    {
        $user = $this->user('ana@example.com', ['tower-a' => 'owner']);
        $expired = $user->createToken('old', ['app'], now()->subMinute())->plainTextToken;
        $this->withToken($expired)->getJson('/api/me')->assertUnauthorized();
        $this->app['auth']->forgetGuards();
        $other = $user->createToken('script', ['other'])->plainTextToken;
        $this->withToken($other)->getJson('/api/me')->assertForbidden();
        $this->app['auth']->forgetGuards();
        $token = $this->login('ana@example.com')->json('token');
        $this->withToken($token)->postJson('/api/auth/logout')->assertOk();
        $this->app['auth']->forgetGuards();
        $this->withToken($token)->getJson('/api/me')->assertUnauthorized();
    }

    public function test_users_only_see_their_towers_and_others_look_nonexistent(): void
    {
        $ana = $this->user('ana@example.com', ['tower-a' => 'owner']);
        $this->user('beto@example.com', ['tower-b' => 'owner']);
        $this->postJson('/api/measurements', $this->measurement('tower-a', 1))->assertCreated();
        $this->postJson('/api/measurements', $this->measurement('tower-b', 1))->assertCreated();
        \Laravel\Sanctum\Sanctum::actingAs($ana, ['app']);
        $this->getJson('/api/measurements?device_id=tower-a')->assertOk()->assertJsonCount(1)
            ->assertJsonPath('0.device_id', 'tower-a');
        // Same 404 whether tower-b exists or not: no enumeration of other users' towers.
        foreach (['tower-b', 'tower-z'] as $tower) {
            $this->getJson("/api/measurements?device_id=$tower")->assertNotFound();
            $this->getJson("/api/measurements/latest?device_id=$tower")->assertNotFound();
            $this->getJson("/api/devices/$tower/status")->assertNotFound();
            $this->postJson("/api/devices/$tower/measurement-requests", [])->assertNotFound();
        }
    }

    public function test_viewer_reads_but_cannot_act_and_cannot_follow_others_requests(): void
    {
        $owner = $this->user('ana@example.com', ['tower-a' => 'owner']);
        $viewer = $this->user('vio@example.com', ['tower-a' => 'viewer']);
        $stranger = $this->user('eve@example.com', ['tower-b' => 'owner']);
        $this->postJson('/api/measurements', $this->measurement('tower-a', 1))->assertCreated();
        \Laravel\Sanctum\Sanctum::actingAs($viewer, ['app']);
        $this->getJson('/api/devices/tower-a/status')->assertOk();
        $this->postJson('/api/devices/tower-a/measurement-requests', [])->assertForbidden();
        \Laravel\Sanctum\Sanctum::actingAs($owner, ['app']);
        $id = $this->postJson('/api/devices/tower-a/measurement-requests', [])->assertStatus(202)->json('id');
        \Laravel\Sanctum\Sanctum::actingAs($viewer, ['app']);
        $this->getJson("/api/measurement-requests/$id")->assertOk();
        \Laravel\Sanctum\Sanctum::actingAs($stranger, ['app']);
        $this->getJson("/api/measurement-requests/$id")->assertNotFound();
    }

    public function test_bridge_routes_need_the_service_token_not_a_user_token(): void
    {
        $owner = $this->user('ana@example.com', ['tower-a' => 'owner']);
        $this->postJson('/api/measurements', $this->measurement('tower-a', 1))->assertCreated();
        $this->getJson('/api/internal/measurements?device_id=tower-a&sequence=1')->assertOk()->assertJsonPath('0.sequence', 1);
        $this->getJson('/api/internal/measurement-requests')->assertOk();
        $this->withHeader('X-HydroMate-Bridge-Token', 'wrong');
        \Laravel\Sanctum\Sanctum::actingAs($owner, ['app']);
        $this->postJson('/api/measurements', $this->measurement('tower-a', 2))->assertForbidden();
        $this->getJson('/api/internal/measurements?device_id=tower-a&sequence=1')->assertForbidden();
        $this->getJson('/api/internal/measurement-requests')->assertForbidden();
        $this->assertDatabaseCount('measurements', 1);
    }

    public function test_production_without_a_bridge_token_fails_closed(): void
    {
        config(['hydromate.bridge_token' => '']);
        $this->app['env'] = 'production';
        $this->postJson('/api/measurements', $this->measurement('tower-a', 1))->assertStatus(503);
        $this->app['env'] = 'testing';
        $this->postJson('/api/measurements', $this->measurement('tower-a', 1))->assertCreated();
    }

    public function test_admin_commands_create_accounts_towers_and_roles(): void
    {
        $this->artisan('hydromate:user', ['email' => 'Ana@Example.com', 'name' => 'Ana', '--generate' => true])
            ->expectsOutputToContain('Contraseña generada')->assertSuccessful();
        $this->artisan('hydromate:tower', ['device_id' => 'hydromate-01', 'name' => 'Torre principal'])->assertSuccessful();
        $this->artisan('hydromate:tower', ['device_id' => 'bad/id', 'name' => 'x'])->assertFailed();
        $this->artisan('hydromate:grant', ['device_id' => 'hydromate-01', 'email' => 'ana@example.com', 'role' => 'admin'])->assertFailed();
        $this->artisan('hydromate:grant', ['device_id' => 'hydromate-01', 'email' => 'ana@example.com', 'role' => 'viewer'])->assertSuccessful();
        $this->artisan('hydromate:grant', ['device_id' => 'hydromate-01', 'email' => 'ana@example.com', 'role' => 'operator'])->assertSuccessful();
        $ana = User::where('email', 'ana@example.com')->first();
        $this->assertSame('operator', $ana->roleFor('hydromate-01'));
        $ana->createToken('phone', ['app']);
        $this->artisan('hydromate:logout-all', ['email' => 'ana@example.com'])->assertSuccessful();
        $this->assertSame(0, $ana->tokens()->count());
        $this->artisan('hydromate:revoke', ['device_id' => 'hydromate-01', 'email' => 'ana@example.com'])->assertSuccessful();
        $this->assertNull($ana->fresh()->roleFor('hydromate-01'));
    }
}
