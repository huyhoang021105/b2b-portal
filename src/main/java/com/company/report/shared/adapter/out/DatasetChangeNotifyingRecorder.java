package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.DatasetChangeListener;
import com.company.report.shared.application.port.JobRunRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link JobRunRecorder} that announces a job's day as changed once its SUCCESS is recorded. Inside an outer
 * transaction (where {@link PostgresJobRunRecorder} itself defers SUCCESS to afterCommit) the announcement
 * waits for the commit and is dropped on rollback. A failing listener is logged and never fails the job.
 * Only runs of {@code announcedJobs} are tracked; others (e.g. backfill bookkeeping rows finished in SQL) pass through.
 */
public class DatasetChangeNotifyingRecorder implements JobRunRecorder {

    private static final Logger log = LoggerFactory.getLogger(DatasetChangeNotifyingRecorder.class);

    private record Target(String jobName, LocalDate day) {
    }

    private final JobRunRecorder delegate;
    private final DatasetChangeListener listener;
    private final Set<String> announcedJobs;
    private final Map<UUID, Target> running = new ConcurrentHashMap<>();

    public DatasetChangeNotifyingRecorder(JobRunRecorder delegate, DatasetChangeListener listener,
                                          Set<String> announcedJobs) {
        this.delegate = Objects.requireNonNull(delegate, "delegate must not be null");
        this.listener = Objects.requireNonNull(listener, "listener must not be null");
        this.announcedJobs = Set.copyOf(announcedJobs);
    }

    /** Runs started and not yet finished through this recorder (bounded by announced jobs in flight). */
    public int trackedRuns() {
        return running.size();
    }

    @Override
    public UUID start(String jobName, LocalDate targetDate) {
        UUID runId = delegate.start(jobName, targetDate);
        if (announcedJobs.contains(jobName)) {
            running.put(runId, new Target(jobName, targetDate));
        }
        return runId;
    }

    @Override
    public void metadata(UUID runId, Map<String, Object> context) {
        delegate.metadata(runId, context);
    }

    @Override
    public void succeed(UUID runId, int recordsProcessed) {
        Target target = running.remove(runId);
        delegate.succeed(runId, recordsProcessed);
        if (target == null) {
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    announce(target);
                }
            });
        } else {
            announce(target);
        }
    }

    @Override
    public void fail(UUID runId, String errorMessage) {
        running.remove(runId);
        delegate.fail(runId, errorMessage);
    }

    private void announce(Target target) {
        try {
            listener.datasetChanged(target.jobName(), target.day());
        } catch (RuntimeException e) {
            log.warn("dataset change not announced job_name={} day={} reason={}",
                    target.jobName(), target.day(), e.getClass().getSimpleName());
        }
    }
}
