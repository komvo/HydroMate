<?php

namespace Tests;

use App\Models\Device;
use App\Models\User;
use Illuminate\Foundation\Testing\TestCase as BaseTestCase;
use Laravel\Sanctum\Sanctum;

abstract class TestCase extends BaseTestCase
{
    protected const BRIDGE_TOKEN = 'test-bridge-token';

    protected function setUp(): void
    {
        parent::setUp();
        // Bridge routes require the service token; tests send it like the real bridge does.
        config(['hydromate.bridge_token' => self::BRIDGE_TOKEN]);
        $this->withHeader('X-HydroMate-Bridge-Token', self::BRIDGE_TOKEN);
    }

    /** Signs in as a new user holding $role on each tower (towers created as needed). */
    protected function actingAsMember(array $deviceIds, string $role = 'owner'): User
    {
        $user = User::factory()->create();
        foreach ($deviceIds as $deviceId) {
            Device::firstOrCreate(['device_id' => $deviceId], ['name' => $deviceId])
                ->users()->attach($user->id, ['role' => $role]);
        }
        Sanctum::actingAs($user, ['app']);
        return $user;
    }
}
