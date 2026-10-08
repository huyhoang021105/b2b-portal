package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.JobRunRecorder;

import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory implementation of {@link JobRunRecorder} for tests and environment without a database.
 */
public class InMemoryJobRunRecorder implements JobRunRecorder {

    public record JobRunEntry(UUID runId, String jobName, LocalDate targetDate,
                              String status, int recordsProcessed, String errorMessage) {}

    private final Map<UUID, JobRunEntry> runs = new ConcurrentHashMap<>();

    private final Map<UUID, Map<String, Object>> contexts = new ConcurrentHashMap<>();
    @Override public void metadata(UUID runId, Map<String, Object> context) {
        if (!runs.containsKey(runId)) throw new IllegalStateException("Unknown job run");
        contexts.compute(runId, (id, old) -> {
            var merged = new java.util.HashMap<String,Object>(old == null ? Map.of() : old);
            merged.putAll(context); return Map.copyOf(merged);
        });
    }
    public Map<String,Object> getMetadata(UUID runId) { return contexts.getOrDefault(runId,Map.of()); }

    @Override
    public UUID start(String jobName, LocalDate targetDate) {
        Objects.requireNonNull(jobName, "jobName must not be null");
        Objects.requireNonNull(targetDate, "targetDate must not be null");
        UUID runId = UUID.randomUUID();
        runs.put(runId, new JobRunEntry(runId, jobName, targetDate, "RUNNING", 0, null));
        return runId;
    }

    @Override
    public void succeed(UUID runId, int recordsProcessed) {
        Objects.requireNonNull(runId, "runId must not be null");
        JobRunEntry current = runs.get(runId);
        if (current == null || !"RUNNING".equals(current.status())) {
            throw new IllegalStateException("Run " + runId + " is not in RUNNING state");
        }
        runs.put(runId, new JobRunEntry(runId, current.jobName(), current.targetDate(),
                "SUCCESS", recordsProcessed, null));
    }

    @Override
    public void fail(UUID runId, String errorMessage) {
        Objects.requireNonNull(runId, "runId must not be null");
        JobRunEntry current = runs.get(runId);
        if (current == null || !"RUNNING".equals(current.status())) {
            throw new IllegalStateException("Run " + runId + " is not in RUNNING state");
        }
        runs.put(runId, new JobRunEntry(runId, current.jobName(), current.targetDate(),
                "FAILED", 0, errorMessage));
    }

    public JobRunEntry getRun(UUID runId) {
        return runs.get(runId);
    }

    public Map<UUID, JobRunEntry> getAllRuns() {
        return runs;
    }
}
