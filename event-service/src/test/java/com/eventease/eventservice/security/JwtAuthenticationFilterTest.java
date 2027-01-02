package com.eventease.eventservice.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAuthenticationFilterTest {

    @Test
    void rejectsSigningSecretsShorterThanThirtyTwoBytes() {
        assertThatThrownBy(() -> new JwtAuthenticationFilter("too-short"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("JWT secret must contain at least 32 bytes");
    }

    @Test
    void acceptsThirtyTwoByteSigningSecret() {
        assertThatCode(() -> new JwtAuthenticationFilter("0123456789abcdef0123456789abcdef"))
                .doesNotThrowAnyException();
    }
}
