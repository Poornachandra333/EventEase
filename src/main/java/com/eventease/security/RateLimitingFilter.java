package com.eventease.security;

import com.eventease.config.RateLimitProperties;
import com.eventease.exception.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class RateLimitingFilter extends OncePerRequestFilter {

    private static final DefaultRedisScript<List> WINDOW_SCRIPT = new DefaultRedisScript<>("""
            local clock = redis.call('TIME')
            local now = (tonumber(clock[1]) * 1000) + math.floor(tonumber(clock[2]) / 1000)
            local window = tonumber(ARGV[1])
            local limit = tonumber(ARGV[2])
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - window)
            local count = redis.call('ZCARD', KEYS[1])
            if count < limit then
              redis.call('ZADD', KEYS[1], now, ARGV[3])
              redis.call('PEXPIRE', KEYS[1], window)
              return {1, limit - count - 1, 0}
            end
            local oldest = redis.call('ZRANGE', KEYS[1], 0, 0, 'WITHSCORES')
            local retry = window - (now - tonumber(oldest[2]))
            return {0, 0, math.max(1, retry)}
            """, List.class);

    private final RateLimitProperties properties;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final TrustedClientIpResolver clientIpResolver;

    public RateLimitingFilter(
            RateLimitProperties properties,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            TrustedClientIpResolver clientIpResolver) {
        this.properties = properties;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.clientIpResolver = clientIpResolver;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (isInfrastructurePath(path) || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String category = categoryFor(path, request.getMethod());
        String identity = identityFor(request);
        String key = "eventease:ratelimit:v1:" + category + ":" + hash(identity);
        long windowMillis = properties.getWindow().toMillis();
        int limit = properties.limitFor(category);
        if (windowMillis <= 0 || limit <= 0) {
            throw new IllegalStateException("Rate limit window and policy limits must be positive");
        }

        List<?> result;
        try {
            result = redisTemplate.execute(WINDOW_SCRIPT, List.of(key),
                    Long.toString(windowMillis), Integer.toString(limit), UUID.randomUUID().toString());
        } catch (DataAccessException exception) {
            log.error("Redis rate-limit check failed; rejecting request ({})",
                    exception.getClass().getSimpleName());
            writeError(request, response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "Request protection is temporarily unavailable. Please retry later.", null);
            return;
        }
        if (result == null || result.size() != 3) {
            log.error("Redis rate-limit check returned an invalid result; rejecting request");
            writeError(request, response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "Request protection is temporarily unavailable. Please retry later.", null);
            return;
        }
        long allowed = ((Number) result.get(0)).longValue();
        long remaining = ((Number) result.get(1)).longValue();
        long retryMillis = ((Number) result.get(2)).longValue();
        response.setHeader("X-Rate-Limit-Remaining", Long.toString(remaining));
        if (allowed == 0) {
            long retrySeconds = Math.max(1, (retryMillis + 999) / 1000);
            writeError(request, response, 429,
                    "Rate limit exceeded. Please retry later.", retrySeconds);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private String categoryFor(String path, String method) {
        String normalizedPath = path.toLowerCase();
        if (normalizedPath.matches(".*/auth/(register|forgot-password|reset-password)(/.*)?")) {
            return "registration";
        }
        if (normalizedPath.startsWith("/api/v1/auth/")) {
            return "auth";
        }
        if (normalizedPath.startsWith("/api/v1/ai/")) {
            return "ai";
        }
        if (normalizedPath.startsWith("/api/v1/bookings/")
                || normalizedPath.equals("/api/v1/bookings")
                || normalizedPath.startsWith("/api/v1/payments/")) {
            return "booking-payment";
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            return "admin";
        }
        if (normalizedPath.startsWith("/api/v1/admin/")
                || (normalizedPath.startsWith("/api/v1/venues")
                && !"GET".equalsIgnoreCase(method))) {
            return "admin";
        }
        return "public-catalog";
    }

    private String identityFor(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getName())) {
            return "user:" + authentication.getName();
        }
        return "ip:" + clientIpResolver.resolve(request.getRemoteAddr(), request.getHeader("X-Forwarded-For"));
    }

    private boolean isInfrastructurePath(String path) {
        return path.startsWith("/actuator") || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs");
    }

    private String hash(String identity) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private void writeError(
            HttpServletRequest request,
            HttpServletResponse response,
            int status,
            String message,
            Long retryAfterSeconds) throws IOException {
        ErrorResponse error = ErrorResponse.builder()
                .timestamp(LocalDateTime.now())
                .status(status)
                .error(status == 429 ? "Too Many Requests" : "Service Unavailable")
                .message(message)
                .path(request.getRequestURI())
                .build();
        response.setStatus(status);
        response.setContentType("application/json");
        if (retryAfterSeconds != null) {
            response.setHeader("Retry-After", Long.toString(retryAfterSeconds));
        }
        objectMapper.writeValue(response.getOutputStream(), error);
    }
}
