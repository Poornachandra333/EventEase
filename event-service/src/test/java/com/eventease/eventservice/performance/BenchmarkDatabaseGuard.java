package com.eventease.eventservice.performance;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.URI;

public class BenchmarkDatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        String databaseUrl = System.getenv("DB_URL");
        if (databaseUrl == null || !databaseUrl.startsWith("jdbc:mysql://")) {
            throw new IllegalStateException("Set DB_URL to the disposable local eventease_event_bench MySQL schema.");
        }

        URI uri = URI.create(databaseUrl.substring("jdbc:".length()));
        String path = uri.getPath();
        boolean localHost = "127.0.0.1".equals(uri.getHost()) || "localhost".equals(uri.getHost());
        if (!localHost || path == null || !"/eventease_event_bench".equals(path)) {
            throw new IllegalStateException("Benchmark refuses non-local or non-benchmark database URL: " + databaseUrl);
        }
    }
}
