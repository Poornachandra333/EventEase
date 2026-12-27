package com.eventease.job;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WeightedFairSchedulingPolicy implements SchedulingPolicy {

    private final int maxJobsPerTenant;

    public WeightedFairSchedulingPolicy(int maxJobsPerTenant) {
        this.maxJobsPerTenant = maxJobsPerTenant;
    }

    @Override
    public List<JobRecord> order(List<JobRecord> jobs) {
        if (jobs == null || jobs.isEmpty()) {
            return List.of();
        }

        Map<String, Integer> tenantsInQueue = new HashMap<>();
        for (JobRecord job : jobs) {
            tenantsInQueue.merge(job.getTenantId(), 1, Integer::sum);
        }

        List<JobRecord> ordered = new ArrayList<>(jobs);
        ordered.sort(Comparator
                .comparingInt((JobRecord job) -> Math.min(tenantsInQueue.getOrDefault(job.getTenantId(), 0), maxJobsPerTenant))
                .reversed()
                .thenComparingInt(job -> job.getPriority().ordinal())
                .thenComparingLong(JobRecord::getAgeSeconds)
                .thenComparing(JobRecord::getQueuedAt)
                .thenComparing(JobRecord::getId));

        return ordered;
    }

    public int getMaxJobsPerTenant() {
        return maxJobsPerTenant;
    }
}
