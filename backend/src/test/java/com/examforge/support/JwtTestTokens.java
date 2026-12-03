package com.examforge.support;

import com.examforge.user.Role;
import org.springframework.boot.test.context.TestComponent;

/**
 * Placeholder token helper wired into {@link AbstractIntegrationTest} during S02 contract freeze.
 * Replaced with real HMAC-SHA256 JWT signing in S03 once the JWT encoder/decoder lands.
 */
@TestComponent
public class JwtTestTokens {

    public String bearerFor(Long userId, String email, Role role) {
        throw new UnsupportedOperationException(
                "Real JWT signing is implemented in S03 (requested for userId=" + userId + ", role=" + role + ").");
    }
}
