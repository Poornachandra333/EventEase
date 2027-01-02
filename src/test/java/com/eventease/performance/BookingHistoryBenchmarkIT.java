package com.eventease.performance;

import com.eventease.dto.booking.BookingResponse;
import com.eventease.service.BookingService;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create",
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "spring.cache.type=none",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        "spring.kafka.admin.fail-fast=false",
        "spring.kafka.bootstrap-servers=127.0.0.1:65534"
})
@ContextConfiguration(initializers = BenchmarkDatabaseGuard.class)
class BookingHistoryBenchmarkIT {

    private static final int BOOKING_COUNT = 100;
    private static final int WARMUP_REQUESTS = 20;
    private static final int ROUNDS = 3;
    private static final int REQUESTS_PER_ROUND = 50;
    private static final String USER_EMAIL = "batch-benchmark@example.test";

    @Autowired
    private BookingService bookingService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SessionFactory sessionFactory;

    @Test
    void benchmarkBookingHistoryLazyAssociations() {
        insertDataset();
        assertThat(jdbcTemplate.queryForObject("select count(*) from bookings", Integer.class))
                .isEqualTo(BOOKING_COUNT);

        Statistics statistics = sessionFactory.getStatistics();
        assertThat(statistics.isStatisticsEnabled()).isTrue();
        int batchSize = sessionFactory.getSessionFactoryOptions().getDefaultBatchFetchSize();

        for (int i = 0; i < WARMUP_REQUESTS; i++) {
            assertSuccessfulRead();
        }

        List<Sample> samples = new ArrayList<>();
        for (int round = 1; round <= ROUNDS; round++) {
            List<Sample> roundSamples = new ArrayList<>();
            for (int request = 0; request < REQUESTS_PER_ROUND; request++) {
                Sample sample = measureRead(statistics, batchSize);
                samples.add(sample);
                roundSamples.add(sample);
            }
            printSummary("round=" + round, roundSamples, batchSize);
        }
        printSummary("overall", samples, batchSize);
    }

    private void insertDataset() {
        jdbcTemplate.update(
                "insert into users (id, name, email, password, role, created_at, updated_at) values (2, ?, ?, ?, 'USER', current_timestamp, current_timestamp)",
                "Benchmark User", USER_EMAIL, "benchmark-only-password");
        jdbcTemplate.update(
                "insert into venues (id, name, address, city, capacity) values (1, ?, ?, ?, 500)",
                "Benchmark Venue", "Benchmark Address", "Benchmark City");

        for (int i = 1; i <= BOOKING_COUNT; i++) {
            jdbcTemplate.update(
                    "insert into events (id, title, description, category, event_date, start_time, end_time, status, venue_id, created_at, updated_at) values (?, ?, ?, ?, '2027-01-01', '09:00:00', '10:00:00', 'PUBLISHED', 1, current_timestamp, current_timestamp)",
                    i, "Benchmark Event " + i, "Synthetic benchmark event", "benchmark");
            jdbcTemplate.update(
                    "insert into ticket_types (id, name, price, total_quantity, available_quantity, event_id) values (?, ?, 25.00, 1000, 1000, ?)",
                    i, "Ticket Type " + i, i);
            jdbcTemplate.update(
                    "insert into bookings (id, booking_reference, user_id, total_amount, status, booked_at) values (?, ?, 2, 25.00, 'CONFIRMED', current_timestamp)",
                    i, String.format("BENCH-%04d", i));
            jdbcTemplate.update(
                    "insert into booking_items (id, booking_id, ticket_type_id, quantity, price_at_booking_time) values (?, ?, ?, 1, 25.00)",
                    i, i, i);
        }
    }

    private void assertSuccessfulRead() {
        Page<BookingResponse> page = bookingService.getUserBookings(
                USER_EMAIL, PageRequest.of(0, BOOKING_COUNT, Sort.by("id").ascending()));
        assertThat(page.getTotalElements()).isEqualTo(BOOKING_COUNT);
        assertThat(page.getContent()).hasSize(BOOKING_COUNT);
        assertThat(page.getContent().get(0).getItems()).hasSize(1);
        for (int index = 0; index < BOOKING_COUNT; index++) {
            assertThat(page.getContent().get(index).getEventTitle())
                    .isEqualTo("Benchmark Event " + (index + 1));
        }
    }

    private Sample measureRead(Statistics statistics, int batchSize) {
        statistics.clear();
        long start = System.nanoTime();
        assertSuccessfulRead();
        double elapsedMs = (System.nanoTime() - start) / 1_000_000.0;
        Sample sample = new Sample(elapsedMs, statistics.getPrepareStatementCount(),
                statistics.getEntityFetchCount(), statistics.getCollectionFetchCount());
        assertBatchFetchBehavior(sample, batchSize);
        return sample;
    }

    private void assertBatchFetchBehavior(Sample sample, int batchSize) {
        String version = System.getProperty("bench.version", "");
        if (version.startsWith("before")) {
            assertThat(sample.statements()).isEqualTo(303);
            assertThat(sample.entityFetches()).isEqualTo(200);
            assertThat(sample.collectionFetches()).isEqualTo(100);
            return;
        }

        assertThat(batchSize).isEqualTo(32);
        assertThat(sample.statements()).isEqualTo(15);
        assertThat(sample.entityFetches()).isEqualTo(8);
        assertThat(sample.collectionFetches()).isEqualTo(4);
    }

    private void printSummary(String label, List<Sample> samples, int batchSize) {
        List<Double> latencies = samples.stream().map(Sample::latencyMs).sorted().toList();
        double averageMs = latencies.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        double averageStatements = samples.stream().mapToLong(Sample::statements).average().orElseThrow();
        double averageEntityFetches = samples.stream().mapToLong(Sample::entityFetches).average().orElseThrow();
        double averageCollectionFetches = samples.stream().mapToLong(Sample::collectionFetches).average().orElseThrow();
        long minStatements = samples.stream().mapToLong(Sample::statements).min().orElseThrow();
        long maxStatements = samples.stream().mapToLong(Sample::statements).max().orElseThrow();
        System.out.printf(
                "BATCH_BENCH version=%s label=%s bookings=%d page_size=%d warmups=%d samples=%d configured_batch_size=%d avg_ms=%.3f p50_ms=%.3f p95_ms=%.3f statements_avg=%.2f statements_min=%d statements_max=%d entity_fetch_avg=%.2f collection_fetch_avg=%.2f%n",
                System.getProperty("bench.version", "unset"), label, BOOKING_COUNT, BOOKING_COUNT,
                WARMUP_REQUESTS, samples.size(), batchSize, averageMs, percentile(latencies, 0.50),
                percentile(latencies, 0.95), averageStatements, minStatements, maxStatements,
                averageEntityFetches, averageCollectionFetches);
    }

    private double percentile(List<Double> sorted, double percentile) {
        int index = Math.max(0, (int) Math.ceil(percentile * sorted.size()) - 1);
        return sorted.get(index);
    }

    private record Sample(double latencyMs, long statements, long entityFetches, long collectionFetches) {
    }
}
