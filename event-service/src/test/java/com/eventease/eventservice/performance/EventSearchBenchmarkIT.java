package com.eventease.eventservice.performance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.jpa.hibernate.ddl-auto=create",
                "spring.jpa.properties.hibernate.generate_statistics=true",
                "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.eventease.eventservice.performance.BenchmarkStatementInspector"
        })
@ContextConfiguration(initializers = BenchmarkDatabaseGuard.class)
class EventSearchBenchmarkIT {

    private static final int EVENT_COUNT = 2_000;
    private static final int VENUE_COUNT = 200;
    private static final int PAGE_SIZE = 50;
    private static final int WARMUP_REQUESTS = 20;
    private static final int ROUNDS = 3;
    private static final int REQUESTS_PER_ROUND = 100;
    private static final int PAGES_TO_EXERCISE = 2;

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SessionFactory sessionFactory;

    @Autowired
    private ObjectMapper objectMapper;

    @LocalServerPort
    private int port;

    @Test
    void benchmarkPaginatedEventSearch() throws Exception {
        insertDataset();
        assertThat(jdbcTemplate.queryForObject("select count(*) from events", Integer.class)).isEqualTo(EVENT_COUNT);
        assertThat(jdbcTemplate.queryForObject("select count(*) from venues", Integer.class)).isEqualTo(VENUE_COUNT);
        assertThat(sessionFactory.getStatistics().isStatisticsEnabled()).isTrue();

        for (int i = 0; i < WARMUP_REQUESTS; i++) {
            assertSuccessfulRequest(i % PAGES_TO_EXERCISE);
        }

        Statistics statistics = sessionFactory.getStatistics();
        List<Sample> samples = new ArrayList<>();
        for (int round = 1; round <= ROUNDS; round++) {
            List<Sample> roundSamples = new ArrayList<>();
            for (int request = 0; request < REQUESTS_PER_ROUND; request++) {
                Sample sample = measureRequest(statistics, request % PAGES_TO_EXERCISE);
                samples.add(sample);
                roundSamples.add(sample);
            }
            printSummary("round=" + round, roundSamples);
        }
        printSummary("overall", samples);
    }

    private void insertDataset() {
        jdbcTemplate.batchUpdate(
                "insert into venues (id, name, address, city, capacity) values (?, ?, ?, ?, ?)",
                new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(java.sql.PreparedStatement ps, int index) throws java.sql.SQLException {
                        int id = index + 1;
                        ps.setInt(1, id);
                        ps.setString(2, "Venue " + id);
                        ps.setString(3, "Benchmark Street " + id);
                        ps.setString(4, "Benchmark City");
                        ps.setInt(5, 500);
                    }

                    @Override
                    public int getBatchSize() {
                        return VENUE_COUNT;
                    }
                });

        Date firstDate = Date.valueOf(LocalDate.of(2027, 1, 1));
        Time startTime = Time.valueOf(LocalTime.of(9, 0));
        Time endTime = Time.valueOf(LocalTime.of(10, 0));
        Timestamp now = Timestamp.valueOf(LocalDateTime.of(2026, 12, 13, 0, 0));
        jdbcTemplate.batchUpdate(
                "insert into events (id, title, description, category, event_date, start_time, end_time, status, venue_id, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(java.sql.PreparedStatement ps, int index) throws java.sql.SQLException {
                        int id = index + 1;
                        ps.setInt(1, id);
                        ps.setString(2, "Benchmark Event " + id);
                        ps.setString(3, "Synthetic event used only by the isolated performance test.");
                        ps.setString(4, "performance-bench");
                        ps.setDate(5, new Date(firstDate.getTime() + (long) index * 86_400_000L));
                        ps.setTime(6, startTime);
                        ps.setTime(7, endTime);
                        ps.setString(8, "PUBLISHED");
                        ps.setInt(9, (index % VENUE_COUNT) + 1);
                        ps.setTimestamp(10, now);
                        ps.setTimestamp(11, now);
                    }

                    @Override
                    public int getBatchSize() {
                        return EVENT_COUNT;
                    }
                });
    }

    private void assertSuccessfulRequest(int page) throws Exception {
        String searchPath = "/api/v1/events?category=performance-bench&page=" + page
                + "&size=" + PAGE_SIZE + "&sort=eventDate,asc";
        ResponseEntity<String> response = http.getForEntity(
                "http://127.0.0.1:" + port + searchPath, String.class);
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("totalElements").asInt()).isEqualTo(EVENT_COUNT);
        assertThat(body.path("content").size()).isEqualTo(PAGE_SIZE);
        assertThat(body.path("number").asInt()).isEqualTo(page);
        assertThat(body.path("content").get(0).path("title").asText())
                .isEqualTo("Benchmark Event " + (page * PAGE_SIZE + 1));
    }

    private Sample measureRequest(Statistics statistics, int page) throws Exception {
        statistics.clear();
        BenchmarkStatementInspector.reset();
        long start = System.nanoTime();
        assertSuccessfulRequest(page);
        double elapsedMs = (System.nanoTime() - start) / 1_000_000.0;
        BenchmarkStatementInspector.Snapshot sql = BenchmarkStatementInspector.snapshot();
        Sample sample = new Sample(elapsedMs, sql.statements(), sql.selects(), sql.venueSelects(),
                statistics.getEntityFetchCount(), statistics.getCollectionFetchCount());
        assertSearchFetchBehavior(sample);
        return sample;
    }

    private void assertSearchFetchBehavior(Sample sample) {
        String version = System.getProperty("bench.version", "");
        if (version.startsWith("before")) {
            assertThat(sample.statements()).isEqualTo(PAGE_SIZE + 2);
            assertThat(sample.venueSelects()).isEqualTo(PAGE_SIZE);
            assertThat(sample.entityFetches()).isEqualTo(PAGE_SIZE);
        } else {
            assertThat(sample.statements()).isEqualTo(2);
            assertThat(sample.venueSelects()).isZero();
            assertThat(sample.entityFetches()).isZero();
        }
    }

    private void printSummary(String label, List<Sample> samples) {
        List<Double> latencies = samples.stream().map(Sample::latencyMs).sorted().toList();
        double averageMs = latencies.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        double averageStatements = samples.stream().mapToLong(Sample::statements).average().orElseThrow();
        double averageSelects = samples.stream().mapToLong(Sample::selects).average().orElseThrow();
        double averageVenueSelects = samples.stream().mapToLong(Sample::venueSelects).average().orElseThrow();
        double averageEntityFetches = samples.stream().mapToLong(Sample::entityFetches).average().orElseThrow();
        long minStatements = samples.stream().mapToLong(Sample::statements).min().orElseThrow();
        long maxStatements = samples.stream().mapToLong(Sample::statements).max().orElseThrow();
        System.out.printf(
                "EVENT_BENCH version=%s label=%s events=%d venues=%d pages=0,1 page_size=%d warmups=%d samples=%d avg_ms=%.3f p50_ms=%.3f p95_ms=%.3f p99_ms=%.3f statements_avg=%.2f statements_min=%d statements_max=%d selects_avg=%.2f venue_selects_avg=%.2f entity_fetch_avg=%.2f collection_fetch_avg=%.2f%n",
                System.getProperty("bench.version", "unset"), label, EVENT_COUNT, VENUE_COUNT, PAGE_SIZE,
                WARMUP_REQUESTS, samples.size(), averageMs, percentile(latencies, 0.50),
                percentile(latencies, 0.95), percentile(latencies, 0.99), averageStatements,
                minStatements, maxStatements, averageSelects, averageVenueSelects, averageEntityFetches,
                samples.stream().mapToLong(Sample::collectionFetches).average().orElseThrow());
    }

    private double percentile(List<Double> sorted, double percentile) {
        int index = Math.max(0, (int) Math.ceil(percentile * sorted.size()) - 1);
        return sorted.get(index);
    }

    private record Sample(double latencyMs, long statements, long selects, long venueSelects,
                          long entityFetches, long collectionFetches) {
    }
}
