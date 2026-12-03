package com.autodev.auth;

import com.autodev.auth.model.Role;
import com.autodev.auth.security.JwtService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static final String TEST_SECRET = "test-secret-key-must-be-at-least-32-bytes-long";

    @Test
    void generatesAndValidatesTokenWithRoleClaim() {
        JwtService jwtService = new JwtService(TEST_SECRET, 3600);
        String token = jwtService.generateToken("reviewer", Role.REVIEWER);

        assertTrue(jwtService.isValid(token));
        assertEquals("reviewer", jwtService.extractUsername(token));
        assertEquals("REVIEWER", jwtService.parseClaims(token).get("role", String.class));
    }

    @Test
    void rejectsTamperedToken() {
        JwtService jwtService = new JwtService(TEST_SECRET, 3600);
        String token = jwtService.generateToken("owner", Role.OWNER);
        String tampered = token.substring(0, token.length() - 3) + "xyz";

        assertFalse(jwtService.isValid(tampered));
    }

    @Test
    void rejectsTooShortSecret() {
        assertThrows(IllegalArgumentException.class, () -> new JwtService("short", 3600));
    }
}
