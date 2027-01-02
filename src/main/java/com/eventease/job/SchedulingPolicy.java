package com.eventease.job;

import java.util.Comparator;
import java.util.List;

public interface SchedulingPolicy {

    Comparator<JobRecord> JOB_COMPARATOR = Comparator
            .comparing((JobRecord job) -> job.getPriority().ordinal(), Comparator.reverseOrder())
            .thenComparing(JobRecord::getQueuedAt)
            .thenComparing(JobRecord::getCreatedAt);

    List<JobRecord> order(List<JobRecord> jobs);
}
