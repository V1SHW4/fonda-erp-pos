package com.fonda.erp.util;

import android.util.Base64;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Salted, slow PBKDF2WithHmacSHA256 PIN hashing. Never stores or logs plaintext PINs.
 */
public final class PinSecurity {
    private static final String ALGO = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 12000;
    private static final int KEY_LENGTH = 256;
    private static final int SALT_BYTES = 16;

    private PinSecurity() {}

    public static class HashResult {
        public final String hashBase64;
        public final String saltBase64;
        public final int iterations;

        public HashResult(String hashBase64, String saltBase64, int iterations) {
            this.hashBase64 = hashBase64;
            this.saltBase64 = saltBase64;
            this.iterations = iterations;
        }
    }

    public static HashResult hashPin(String pin) {
        try {
            byte[] salt = new byte[SALT_BYTES];
            new SecureRandom().nextBytes(salt);
            byte[] hash = derive(pin.toCharArray(), salt, ITERATIONS);
            return new HashResult(
                    Base64.encodeToString(hash, Base64.NO_WRAP),
                    Base64.encodeToString(salt, Base64.NO_WRAP),
                    ITERATIONS
            );
        } catch (Exception e) {
            throw new RuntimeException("Failed to hash PIN", e);
        }
    }

    public static boolean verifyPin(String pin, String storedHashB64, String saltB64, int iterations) {
        if (pin == null || storedHashB64 == null || saltB64 == null) return false;
        try {
            byte[] salt = Base64.decode(saltB64, Base64.NO_WRAP);
            byte[] expected = Base64.decode(storedHashB64, Base64.NO_WRAP);
            byte[] actual = derive(pin.toCharArray(), salt, iterations > 0 ? iterations : ITERATIONS);
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] derive(char[] pin, byte[] salt, int iterations) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin, salt, iterations, KEY_LENGTH);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance(ALGO);
            return skf.generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    /** Retry throttling backoff in milliseconds after consecutive failures. */
    public static long getLockoutDelayMs(int failedAttempts) {
        if (failedAttempts < 3) return 0L;
        if (failedAttempts == 3) return 5_000L;
        if (failedAttempts == 4) return 15_000L;
        if (failedAttempts == 5) return 30_000L;
        return 60_000L;
    }
}
