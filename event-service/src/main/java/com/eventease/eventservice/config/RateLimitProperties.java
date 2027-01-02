package com.eventease.eventservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Component
@Validated
@ConfigurationProperties(prefix = "app.rate-limit")
public class RateLimitProperties {

    @NotNull
    private Duration window = Duration.ofMinutes(1);

    @Min(1)
    private int auth = 10;

    @Min(1)
    private int registration = 5;

    @Min(1)
    private int publicCatalog = 120;

    @Min(1)
    private int ai = 8;

    @Min(1)
    private int bookingPayment = 20;

    @Min(1)
    private int admin = 60;
    private List<String> trustedProxies = new ArrayList<>();

    public Duration getWindow() {
        return window;
    }

    public void setWindow(Duration window) {
        this.window = window;
    }

    public int getAuth() {
        return auth;
    }

    public void setAuth(int auth) {
        this.auth = auth;
    }

    public int getRegistration() {
        return registration;
    }

    public void setRegistration(int registration) {
        this.registration = registration;
    }

    public int getPublicCatalog() {
        return publicCatalog;
    }

    public void setPublicCatalog(int publicCatalog) {
        this.publicCatalog = publicCatalog;
    }

    public int getAi() {
        return ai;
    }

    public void setAi(int ai) {
        this.ai = ai;
    }

    public int getBookingPayment() {
        return bookingPayment;
    }

    public void setBookingPayment(int bookingPayment) {
        this.bookingPayment = bookingPayment;
    }

    public int getAdmin() {
        return admin;
    }

    public void setAdmin(int admin) {
        this.admin = admin;
    }

    public List<String> getTrustedProxies() {
        return trustedProxies;
    }

    public void setTrustedProxies(List<String> trustedProxies) {
        this.trustedProxies = trustedProxies == null ? new ArrayList<>() : new ArrayList<>(trustedProxies);
    }

    @AssertTrue
    public boolean isWindowPositive() {
        return window != null && !window.isZero() && !window.isNegative();
    }

    public int limitFor(String category) {
        return switch (category) {
            case "auth" -> auth;
            case "registration" -> registration;
            case "ai" -> ai;
            case "booking-payment" -> bookingPayment;
            case "admin" -> admin;
            default -> publicCatalog;
        };
    }
}
