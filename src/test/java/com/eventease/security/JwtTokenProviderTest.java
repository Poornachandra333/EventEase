package com.eventease.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenProviderTest {

    @Test
    void rejectsSigningSecretsShorterThanThirtyTwoBytes() {
        assertThatThrownBy(() -> new JwtTokenProvider("too-short", 60_000))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("JWT secret must contain at least 32 bytes");
    }

    @Test
    void acceptsThirtyTwoByteSigningSecret() {
        assertThatCode(() -> new JwtTokenProvider("0123456789abcdef0123456789abcdef", 60_000))
                .doesNotThrowAnyException();
    }
}
