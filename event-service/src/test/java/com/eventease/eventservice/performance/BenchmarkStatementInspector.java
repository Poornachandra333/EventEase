package com.eventease.eventservice.performance;

import org.hibernate.resource.jdbc.spi.StatementInspector;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class BenchmarkStatementInspector implements StatementInspector {

    private static final AtomicBoolean ACTIVE = new AtomicBoolean();
    private static final AtomicLong STATEMENTS = new AtomicLong();
    private static final AtomicLong SELECTS = new AtomicLong();
    private static final AtomicLong VENUE_SELECTS = new AtomicLong();

    public static void reset() {
        STATEMENTS.set(0);
        SELECTS.set(0);
        VENUE_SELECTS.set(0);
        ACTIVE.set(true);
    }

    public static Snapshot snapshot() {
        ACTIVE.set(false);
        return new Snapshot(STATEMENTS.get(), SELECTS.get(), VENUE_SELECTS.get());
    }

    @Override
    public String inspect(String sql) {
        if (ACTIVE.get()) {
            String normalized = sql.toLowerCase(Locale.ROOT);
            STATEMENTS.incrementAndGet();
            if (normalized.stripLeading().startsWith("select")) {
                SELECTS.incrementAndGet();
                if (normalized.contains("from venues") && !normalized.contains("join venues")) {
                    VENUE_SELECTS.incrementAndGet();
                }
            }
        }
        return sql;
    }

    public record Snapshot(long statements, long selects, long venueSelects) {
    }
}
