package com.eventease.job;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.Map;

public class JobRequest {

    @NotBlank(message = "Job type is required")
    @Size(max = 128, message = "Job type must be at most 128 characters")
    private String jobType;

    @NotNull(message = "Payload is required")
    private Map<String, Object> payload;

    @NotNull(message = "Priority is required")
    private JobPriority priority;

    @NotBlank(message = "Tenant identifier is required")
    private String tenantId;

    @Min(value = 1, message = "Resource units must be positive")
    private int resourceUnits;

    private OffsetDateTime deadline;

    private String idempotencyKey;

    @Min(value = 0, message = "Retry count must be greater than or equal to 0")
    private int maxAttempts = 3;

    public JobRequest() {
    }

    public String getJobType() {
        return jobType;
    }

    public void setJobType(String jobType) {
        this.jobType = jobType;
    }

    public Map<String, Object> getPayload() {
        return payload;
    }

    public void setPayload(Map<String, Object> payload) {
        this.payload = payload;
    }

    public JobPriority getPriority() {
        return priority;
    }

    public void setPriority(JobPriority priority) {
        this.priority = priority;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public int getResourceUnits() {
        return resourceUnits;
    }

    public void setResourceUnits(int resourceUnits) {
        this.resourceUnits = resourceUnits;
    }

    public OffsetDateTime getDeadline() {
        return deadline;
    }

    public void setDeadline(OffsetDateTime deadline) {
        this.deadline = deadline;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }
}
