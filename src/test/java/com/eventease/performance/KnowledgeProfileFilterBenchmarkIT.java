package com.eventease.performance;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;

import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create",
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ContextConfiguration(initializers = BenchmarkDatabaseGuard.class)
class KnowledgeProfileFilterBenchmarkIT {

    private static final int CHUNK_COUNT = 1_000;
    private static final int ACTIVE_PROFILE_CHUNKS = 100;
    private static final int CASE_VARIANT_CHUNKS = 10;
    private static final int WARMUP_READS = 5;
    private static final int ROUNDS = 3;
    private static final int READS_PER_ROUND = 25;
    private static final String ACTIVE_PROFILE = "gemini-embedding-001/768";
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void benchmarkEmbeddingProfileDatabaseFilter() throws ReflectiveOperationException {
        createBenchmarkTable();
        insertDataset();
        assertThat(jdbcTemplate.queryForObject("select count(*) from ai_knowledge_chunks", Integer.class))
                .isEqualTo(CHUNK_COUNT);
        RepositoryAccess repository = findRepositoryAccess();
        assertThat(repository).as("The active worktree should expose the knowledge chunk profile finder").isNotNull();

        for (int i = 0; i < WARMUP_READS; i++) {
            readAllProfiles(repository);
            readActiveProfile(repository);
        }

        List<Sample> unfilteredSamples = new ArrayList<>();
        List<Sample> filteredSamples = new ArrayList<>();
        for (int round = 1; round <= ROUNDS; round++) {
            List<Sample> roundUnfiltered = new ArrayList<>();
            List<Sample> roundFiltered = new ArrayList<>();
            for (int read = 0; read < READS_PER_ROUND; read++) {
                if ((read & 1) == 0) {
                    roundUnfiltered.add(readAllProfiles(repository));
                    roundFiltered.add(readActiveProfile(repository));
                } else {
                    roundFiltered.add(readActiveProfile(repository));
                    roundUnfiltered.add(readAllProfiles(repository));
                }
            }
            unfilteredSamples.addAll(roundUnfiltered);
            filteredSamples.addAll(roundFiltered);
            printSummary("unfiltered", round, roundUnfiltered);
            printSummary("database-filtered", round, roundFiltered);
        }

        printSummary("unfiltered", "overall", unfilteredSamples);
        printSummary("database-filtered", "overall", filteredSamples);
        assertThat(unfilteredSamples).allSatisfy(sample ->
                assertThat(sample.exactProfileRows()).isEqualTo(ACTIVE_PROFILE_CHUNKS));
        assertThat(filteredSamples).allSatisfy(sample ->
                assertThat(sample.exactProfileRows()).isEqualTo(ACTIVE_PROFILE_CHUNKS));
    }

    private void createBenchmarkTable() {
        jdbcTemplate.execute("""
                create table if not exists ai_knowledge_chunks (
                    id bigint not null auto_increment primary key,
                    source_id varchar(128) not null,
                    source_title varchar(255) not null,
                    document_type varchar(64) not null,
                    chunk_index integer not null,
                    chunk_content text not null,
                    embedding_json json not null,
                    embedding_profile varchar(128) not null,
                    source_updated_at timestamp(6) not null,
                    unique key uk_bench_source_chunk (source_id, chunk_index),
                    key idx_bench_source (source_id),
                    key idx_bench_type (document_type)
                ) engine=InnoDB
                """);
    }

    private void insertDataset() {
        String content = "Benchmark knowledge text. ".repeat(40);
        Timestamp updatedAt = Timestamp.from(Instant.parse("2026-01-01T00:00:00Z"));
        jdbcTemplate.batchUpdate(
                """
                        insert into ai_knowledge_chunks
                            (source_id, source_title, document_type, chunk_index, chunk_content,
                             embedding_json, embedding_profile, source_updated_at)
                        values (?, ?, 'faq', 0, ?, '[0.1,0.2,0.3]', ?, ?)
                        """,
                new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
                    @Override
                    public void setValues(java.sql.PreparedStatement ps, int index) throws java.sql.SQLException {
                        ps.setString(1, "benchmark-source-" + index);
                        ps.setString(2, "Benchmark source " + index);
                        ps.setString(3, content);
                        ps.setString(4, profileFor(index));
                        ps.setTimestamp(5, updatedAt);
                    }

                    @Override
                    public int getBatchSize() {
                        return CHUNK_COUNT;
                    }
                });
    }

    private String profileFor(int index) {
        if (index < ACTIVE_PROFILE_CHUNKS) {
            return ACTIVE_PROFILE;
        }
        if (index < ACTIVE_PROFILE_CHUNKS + CASE_VARIANT_CHUNKS) {
            return ACTIVE_PROFILE.toUpperCase(java.util.Locale.ROOT);
        }
        return "legacy-embedding-" + (index % 5) + "/768";
    }

    private Sample readAllProfiles(RepositoryAccess repository) throws ReflectiveOperationException {
        return readRepository(repository, false);
    }

    private Sample readActiveProfile(RepositoryAccess repository) throws ReflectiveOperationException {
        return readRepository(repository, true);
    }

    private Sample readRepository(RepositoryAccess repository, boolean filtered)
            throws ReflectiveOperationException {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        long start = System.nanoTime();
        List<?> chunks = filtered
                ? repository.findByEmbeddingProfile(ACTIVE_PROFILE)
                : repository.findAll();
        int exactProfileRows = 0;
        for (Object chunk : chunks) {
            if (ACTIVE_PROFILE.equals(repository.embeddingProfile(chunk))) {
                exactProfileRows++;
            }
        }
        double elapsedMs = (System.nanoTime() - start) / 1_000_000.0;
        long statements = statistics.getPrepareStatementCount();
        assertThat(statements).isEqualTo(1);
        return new Sample(elapsedMs, chunks.size(), exactProfileRows, statements);
    }

    private RepositoryAccess findRepositoryAccess() throws ReflectiveOperationException {
        Class<?> repositoryType = Class.forName("com.eventease.repository.KnowledgeChunkRepository");
        Class<?> chunkType = Class.forName("com.eventease.entity.KnowledgeChunk");
        Object repository = applicationContext.getBean(repositoryType);
        return new RepositoryAccess(repository, repositoryType.getMethod("findAll"),
                repositoryType.getMethod("findByEmbeddingProfile", String.class),
                chunkType.getMethod("getEmbeddingProfile"));
    }

    private void printSummary(String label, Object round, List<Sample> samples) {
        List<Double> latencies = samples.stream().map(Sample::latencyMs).sorted().toList();
        double averageMs = latencies.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        double averageRows = samples.stream().mapToInt(Sample::rowsReturned).average().orElseThrow();
        int minRows = samples.stream().mapToInt(Sample::rowsReturned).min().orElseThrow();
        int maxRows = samples.stream().mapToInt(Sample::rowsReturned).max().orElseThrow();
        double averageExactRows = samples.stream().mapToInt(Sample::exactProfileRows).average().orElseThrow();
        double averageStatements = samples.stream().mapToLong(Sample::statements).average().orElseThrow();
        System.out.printf(
                "PROFILE_BENCH version=%s label=%s round=%s chunks=%d warmups_per_query=%d samples=%d avg_ms=%.3f p50_ms=%.3f p95_ms=%.3f rows_returned_avg=%.2f rows_min=%d rows_max=%d exact_profile_rows_avg=%.2f statements_per_read=%.2f%n",
                System.getProperty("bench.version", "working-tree"),
                label, round, CHUNK_COUNT, WARMUP_READS, samples.size(), averageMs,
                percentile(latencies, 0.50), percentile(latencies, 0.95),
                averageRows, minRows, maxRows, averageExactRows, averageStatements);
    }

    private double percentile(List<Double> sorted, double percentile) {
        int index = Math.max(0, (int) Math.ceil(percentile * sorted.size()) - 1);
        return sorted.get(index);
    }

    private record RepositoryAccess(Object repository, Method findAllMethod, Method findByEmbeddingProfileMethod,
                                    Method embeddingProfileGetter) {
        private List<?> findAll() throws ReflectiveOperationException {
            return invokeList(findAllMethod);
        }

        private List<?> findByEmbeddingProfile(String profile) throws ReflectiveOperationException {
            return invokeList(findByEmbeddingProfileMethod, profile);
        }

        private String embeddingProfile(Object chunk) throws ReflectiveOperationException {
            return (String) embeddingProfileGetter.invoke(chunk);
        }

        private List<?> invokeList(Method method, Object... arguments) throws ReflectiveOperationException {
            try {
                return (List<?>) method.invoke(repository, arguments);
            } catch (InvocationTargetException exception) {
                throw new IllegalStateException("Knowledge chunk repository query failed", exception.getCause());
            }
        }
    }

    private record Sample(double latencyMs, int rowsReturned, int exactProfileRows, long statements) {
    }
}
