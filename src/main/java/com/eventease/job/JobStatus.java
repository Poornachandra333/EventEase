package com.eventease.job;

public enum JobStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    RETRY_SCHEDULED,
    CANCELLED
}