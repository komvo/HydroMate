<?php

namespace Tests\Feature;

use Tests\TestCase;

class VersionTest extends TestCase
{
    public function test_version_is_public_and_only_shows_the_commit(): void
    {
        config(['hydromate.commit' => 'abc123']);

        $this->getJson('/api/version')
            ->assertOk()
            ->assertExactJson(['commit' => 'abc123']);
    }
}
