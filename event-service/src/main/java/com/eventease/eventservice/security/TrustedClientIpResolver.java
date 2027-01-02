package com.eventease.eventservice.security;

import com.eventease.eventservice.config.RateLimitProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class TrustedClientIpResolver {

    private final RateLimitProperties properties;

    public TrustedClientIpResolver(RateLimitProperties properties) {
        this.properties = properties;
    }

    public String resolve(String remoteAddress, String forwardedFor) {
        String remote = normalize(remoteAddress);
        Set<String> trusted = properties.getTrustedProxies().stream()
                .filter(TrustedClientIpResolver::isIpLiteral)
                .map(TrustedClientIpResolver::normalize)
                .collect(Collectors.toUnmodifiableSet());
        if (!trusted.contains(remote) || !StringUtils.hasText(forwardedFor)) {
            return remote;
        }
        List<String> forwardedValues = Arrays.stream(forwardedFor.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
        if (forwardedValues.isEmpty() || forwardedValues.stream().anyMatch(value -> !isIpLiteral(value))) {
            return remote;
        }
        List<String> forwardedHops = forwardedValues.stream()
                .map(TrustedClientIpResolver::normalize)
                .toList();
        String client = remote;
        for (int index = forwardedHops.size() - 1; index >= 0 && trusted.contains(client); index--) {
            client = forwardedHops.get(index);
        }
        return client;
    }

    private static String normalize(String address) {
        if (!StringUtils.hasText(address)) {
            return "unknown";
        }
        String value = address.trim();
        if (!isIpLiteral(value)) {
            return value;
        }
        try {
            return InetAddress.getByName(value).getHostAddress();
        } catch (UnknownHostException exception) {
            return value;
        }
    }

    private static boolean isIpLiteral(String value) {
        if (value.matches("(?:\\d{1,3}\\.){3}\\d{1,3}")) {
            return Arrays.stream(value.split("\\.")).allMatch(octet -> Integer.parseInt(octet) <= 255);
        }
        if (!value.matches("(?i)[0-9a-f]*:[0-9a-f:.]+")) {
            return false;
        }
        try {
            return InetAddress.getByName(value).getHostAddress().contains(":");
        } catch (UnknownHostException exception) {
            return false;
        }
    }
}
