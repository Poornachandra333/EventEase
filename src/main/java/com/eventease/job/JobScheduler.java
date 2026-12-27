package com.eventease.job;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class JobScheduler {

    private final Clock clock;
    private final SchedulingPolicy schedulingPolicy;
    private final int maxConcurrentJobs;
    private final int maxConcurrentPerTenant;

    public JobScheduler(Clock clock, SchedulingPolicy schedulingPolicy, int maxConcurrentJobs, int maxConcurrentPerTenant) {
        this.clock = clock;
        this.schedulingPolicy = schedulingPolicy;
        this.maxConcurrentJobs = maxConcurrentJobs;
        this.maxConcurrentPerTenant = maxConcurrentPerTenant;
    }

    public List<JobRecord> schedule(List<JobRecord> jobs) {
        if (jobs == null || jobs.isEmpty()) {
            return List.of();
        }

        List<JobRecord> ordered = schedulingPolicy.order(jobs);
        List<JobRecord> selected = new ArrayList<>();
        Map<String, Integer> tenantUsage = new HashMap<>();
        int runningCount = 0;

        for (JobRecord job : ordered) {
            if (runningCount >= maxConcurrentJobs) {
                break;
            }

            int tenantCount = tenantUsage.getOrDefault(job.getTenantId(), 0);
            if (tenantCount >= maxConcurrentPerTenant) {
                continue;
            }

            if (job.getStatus() == JobStatus.QUEUED || job.getStatus() == JobStatus.RETRY_SCHEDULED) {
                selected.add(job);
                runningCount++;
                tenantUsage.merge(job.getTenantId(), 1, Integer::sum);
            }
        }

        return selected;
    }

    public boolean isStarvationPrevented(JobRecord job) {
        return job.getAgeSeconds() <= 300 || job.getPriority() != JobPriority.LOW;
    }

    public static JobRecord createJob(String id, String tenantId, JobPriority priority, int resourceUnits, Instant createdAt,
                                     JobStatus status, int retryCount) {
        Instant queuedAt = createdAt;
        long ageSeconds = Math.max(0, Instant.now(Clock.systemUTC()).getEpochSecond() - createdAt.getEpochSecond());
        return new JobRecord(id, tenantId, priority, resourceUnits, createdAt, queuedAt, ageSeconds, retryCount, status);
    }

    public int getMaxConcurrentJobs() {
        return maxConcurrentJobs;
    }

    public int getMaxConcurrentPerTenant() {
        return maxConcurrentPerTenant;
    }
}
