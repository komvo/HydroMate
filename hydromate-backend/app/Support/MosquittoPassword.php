<?php

namespace App\Support;

/**
 * Password hashes in the format of mosquitto_passwd (Mosquitto 2.0):
 * "$7$<iterations>$<base64 salt>$<base64 PBKDF2-HMAC-SHA512>", 12-byte salt, 64-byte hash.
 */
final class MosquittoPassword
{
    public const ITERATIONS = 101;

    public static function hash(string $password, ?string $salt = null): string
    {
        $salt ??= random_bytes(12);
        $hash = hash_pbkdf2('sha512', $password, $salt, self::ITERATIONS, 64, true);
        return '$7$'.self::ITERATIONS.'$'.base64_encode($salt).'$'.base64_encode($hash);
    }

    public static function verify(string $password, string $encoded): bool
    {
        $parts = explode('$', $encoded);
        if (count($parts) !== 5 || $parts[1] !== '7') {
            return false;
        }
        $salt = base64_decode($parts[3], true);
        $expected = base64_decode($parts[4], true);
        if ($salt === false || $expected === false) {
            return false;
        }
        return hash_equals($expected, hash_pbkdf2('sha512', $password, $salt, (int) $parts[2], strlen($expected), true));
    }
}
