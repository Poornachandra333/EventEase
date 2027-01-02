package com.eventease.security;

import com.eventease.config.RateLimitProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockFilterChain;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RateLimitingFilterTest {

    private StringRedisTemplate redisTemplate;
    private RateLimitingFilter filter;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        RateLimitProperties properties = new RateLimitProperties();
        ObjectMapper objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        filter = new RateLimitingFilter(properties, redisTemplate, objectMapper,
                new TrustedClientIpResolver(properties));
    }

    @Test
    void redisPolicyAllowsRequestUnderLimit() throws Exception {
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any(Object[].class)))
                .thenReturn(List.of(1L, 7L, 0L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("X-Rate-Limit-Remaining")).isEqualTo("7");
    }

    @Test
    void exceededPolicyReturns429AndRetryAfter() throws Exception {
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any(Object[].class)))
                .thenReturn(List.of(0L, 0L, 1500L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("2");
        assertThat(response.getContentAsString()).contains("\"error\":\"Too Many Requests\"");
    }

    @Test
    void redisFailureFailsClosedWithoutLeakingInfrastructureDetails() throws Exception {
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new DataAccessResourceFailureException("private Redis endpoint"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request(), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString())
                .contains("temporarily unavailable")
                .doesNotContain("private Redis endpoint");
    }

    @Test
    void forwardedAddressIsUsedOnlyWhenImmediatePeerIsConfiguredAsTrusted() {
        RateLimitProperties properties = new RateLimitProperties();
        TrustedClientIpResolver resolver = new TrustedClientIpResolver(properties);

        assertThat(resolver.resolve("198.51.100.24", "203.0.113.50"))
                .isEqualTo("198.51.100.24");

        properties.setTrustedProxies(List.of("198.51.100.24"));
        assertThat(new TrustedClientIpResolver(properties).resolve("198.51.100.24", "203.0.113.50"))
                .isEqualTo("203.0.113.50");
        assertThat(new TrustedClientIpResolver(properties).resolve("198.51.100.24", "untrusted.example"))
                .isEqualTo("198.51.100.24");
    }

    private MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/ai/chat");
        request.setRemoteAddr("198.51.100.24");
        request.addHeader("X-Forwarded-For", "203.0.113.50");
        return request;
    }
}
