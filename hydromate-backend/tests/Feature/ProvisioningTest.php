<?php

namespace Tests\Feature;

use App\Models\Device;
use App\Models\User;
use App\Support\MosquittoPassword;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Laravel\Sanctum\Sanctum;
use Tests\TestCase;

/** D86: self-service accounts, towers that announce themselves and claiming by code. */
class ProvisioningTest extends TestCase
{
    use RefreshDatabase;

    private const SECRET = 'aa11aa11aa11aa11aa11aa11aa11aa11aa11aa11aa11aa11aa11aa11aa11aa11';

    protected function setUp(): void
    {
        parent::setUp();
        Cache::flush();
    }

    private function announce(string $device = 'hydromate-a1b2c3', string $code = 'CODIGO-123', string $secret = self::SECRET)
    {
        return $this->withoutHeader('X-HydroMate-Bridge-Token')->postJson('/api/devices/announce', [
            'device_id' => $device, 'secret' => $secret, 'pop_hash' => hash('sha256', "$device:$code"),
        ]);
    }

    public function test_register_creates_an_account_with_a_token_and_no_towers(): void
    {
        $response = $this->withoutHeader('X-HydroMate-Bridge-Token')->postJson('/api/auth/register', [
            'name' => 'Kevin', 'email' => 'Kevin@Example.com', 'password' => 'una clave larga', 'device_name' => 'Pixel',
        ])->assertCreated()->assertJsonPath('user.email', 'kevin@example.com')->assertJsonPath('devices', []);
        $this->withToken($response->json('token'))->getJson('/api/me')->assertOk()->assertJsonPath('user.name', 'Kevin');

        $this->postJson('/api/auth/register', ['name' => 'Otro', 'email' => 'kevin@example.com',
            'password' => 'una clave larga', 'device_name' => 'Pixel'])->assertStatus(422)->assertJsonValidationErrors('email');
        $this->postJson('/api/auth/register', ['name' => 'Corta', 'email' => 'corta@example.com',
            'password' => 'corta', 'device_name' => 'Pixel'])->assertStatus(422)->assertJsonValidationErrors('password');
    }

    public function test_announce_creates_the_tower_and_returns_working_mqtt_credentials(): void
    {
        $response = $this->announce()->assertOk()
            ->assertJsonPath('mqtt_username', 'hydromate-a1b2c3')->assertJsonPath('claimed', false);
        $device = Device::where('device_id', 'hydromate-a1b2c3')->firstOrFail();
        $this->assertTrue(MosquittoPassword::verify($response->json('mqtt_password'), $device->mqtt_password_hash));
        $this->assertStringNotContainsString($response->json('mqtt_password'), json_encode($device->toArray()));

        $passwd = $this->withHeader('X-HydroMate-Bridge-Token', self::BRIDGE_TOKEN)->get('/api/internal/mqtt/passwd')->assertOk()->getContent();
        $this->assertSame("hydromate-a1b2c3:{$device->mqtt_password_hash}\n", $passwd);
    }

    public function test_another_secret_cannot_take_an_announced_id_but_the_same_tower_can_return(): void
    {
        $this->announce()->assertOk();
        $this->announce(secret: str_repeat('b', 64))->assertStatus(409)->assertJsonPath('code', 'ID_TAKEN');
        $first = Device::firstWhere('device_id', 'hydromate-a1b2c3')->mqtt_password_hash;
        $this->announce(code: 'NUEVO-CODIGO')->assertOk();
        $this->assertNotSame($first, Device::firstWhere('device_id', 'hydromate-a1b2c3')->mqtt_password_hash);
    }

    public function test_a_tower_made_by_the_administrator_gets_its_secret_on_first_announce(): void
    {
        Device::create(['device_id' => 'hydromate-01', 'name' => 'Torre principal']);
        $this->announce('hydromate-01')->assertOk();
        $this->assertSame('Torre principal', Device::firstWhere('device_id', 'hydromate-01')->name);
        $this->announce('hydromate-01', secret: str_repeat('c', 64))->assertStatus(409);
    }

    public function test_reserved_mqtt_users_and_bad_input_are_rejected(): void
    {
        $this->announce('hydromate-bridge')->assertStatus(422);
        $this->withoutHeader('X-HydroMate-Bridge-Token')->postJson('/api/devices/announce', [
            'device_id' => 'torre', 'secret' => 'corto', 'pop_hash' => 'x',
        ])->assertStatus(422);
    }

    public function test_claim_with_the_right_code_makes_the_user_owner_and_renames(): void
    {
        $this->announce()->assertOk();
        $user = User::factory()->create();
        Sanctum::actingAs($user, ['app']);
        $this->postJson('/api/devices/claim', ['device_id' => 'hydromate-a1b2c3', 'code' => 'CODIGO-MAL'])
            ->assertStatus(422)->assertJsonPath('code', 'BAD_CODE');
        $this->postJson('/api/devices/claim', ['device_id' => 'hydromate-a1b2c3', 'code' => 'CODIGO-123', 'name' => 'Lechugas'])
            ->assertOk()->assertJsonPath('role', 'owner')->assertJsonPath('name', 'Lechugas');
        $this->assertSame('owner', $user->roleFor('hydromate-a1b2c3'));
        $this->getJson('/api/me')->assertJsonPath('devices.0.device_id', 'hydromate-a1b2c3');
        $this->announce()->assertJsonPath('claimed', true);
    }

    public function test_leaving_a_tower_removes_only_my_membership_and_the_code_brings_it_back(): void
    {
        $this->announce()->assertOk();
        $other = User::factory()->create();
        $user = User::factory()->create();
        Sanctum::actingAs($other, ['app']);
        $this->postJson('/api/devices/claim', ['device_id' => 'hydromate-a1b2c3', 'code' => 'CODIGO-123'])->assertOk();
        Sanctum::actingAs($user, ['app']);
        $this->deleteJson('/api/devices/hydromate-a1b2c3/membership')->assertNotFound();
        $this->postJson('/api/devices/claim', ['device_id' => 'hydromate-a1b2c3', 'code' => 'CODIGO-123'])->assertOk();

        $this->deleteJson('/api/devices/hydromate-a1b2c3/membership')->assertNoContent();
        $this->getJson('/api/me')->assertJsonPath('devices', []);
        $this->assertSame('owner', $other->roleFor('hydromate-a1b2c3'));
        $this->assertDatabaseHas('devices', ['device_id' => 'hydromate-a1b2c3']);
        $this->deleteJson('/api/devices/hydromate-a1b2c3/membership')->assertNotFound();

        $this->postJson('/api/devices/claim', ['device_id' => 'hydromate-a1b2c3', 'code' => 'CODIGO-123'])->assertOk();
        $this->getJson('/api/me')->assertJsonPath('devices.0.device_id', 'hydromate-a1b2c3');
    }

    public function test_claim_before_the_tower_announces_asks_to_wait(): void
    {
        Sanctum::actingAs(User::factory()->create(), ['app']);
        $this->postJson('/api/devices/claim', ['device_id' => 'hydromate-zzz', 'code' => 'CODIGO-123'])
            ->assertNotFound()->assertJsonPath('code', 'NOT_ANNOUNCED');
    }

    public function test_claim_needs_a_signed_in_user_and_passwd_needs_the_bridge(): void
    {
        $this->announce()->assertOk();
        $this->withoutHeader('X-HydroMate-Bridge-Token')
            ->postJson('/api/devices/claim', ['device_id' => 'hydromate-a1b2c3', 'code' => 'CODIGO-123'])->assertUnauthorized();
        $this->withHeader('X-HydroMate-Bridge-Token', 'malo')->get('/api/internal/mqtt/passwd')->assertForbidden();
    }

    public function test_mosquitto_hash_format_matches_mosquitto_passwd(): void
    {
        $encoded = MosquittoPassword::hash('secreto', str_repeat("\x01", 12));
        $this->assertMatchesRegularExpression('/^\$7\$101\$AQEBAQEBAQEBAQEB\$[A-Za-z0-9+\/]{86}==$/', $encoded);
        $this->assertTrue(MosquittoPassword::verify('secreto', $encoded));
        $this->assertFalse(MosquittoPassword::verify('otro', $encoded));
    }
}
