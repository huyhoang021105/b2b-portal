package com.company.report.shared.adapter.out;

import com.company.report.shared.application.port.DatasetChangeListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Hands each committed dataset change to the listeners on {@code executor}, never on the job's thread: a job
 * that committed inside an outer transaction (backfill) is announced from afterCommit while that transaction's
 * connection is still bound, so a listener running there would write through it. Each listener is isolated
 * (one failing does not skip the others) and calls are coalesced: while a call for (listener, job) is queued and
 * not started, further changes of that job are covered by it. Not a DatasetChangeListener bean on purpose.
 */
public class AsyncDatasetChangeDispatcher implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AsyncDatasetChangeDispatcher.class);
    private static final long DRAIN_SECONDS = 60;

    private final List<DatasetChangeListener> listeners;
    private final Executor executor;
    private final Set<String> queued = ConcurrentHashMap.newKeySet();

    public AsyncDatasetChangeDispatcher(List<DatasetChangeListener> listeners, Executor executor) {
        this.listeners = List.copyOf(listeners);
        this.executor = Objects.requireNonNull(executor, "executor must not be null");
    }

    public void datasetChanged(String jobName, LocalDate day) {
        for (int i = 0; i < listeners.size(); i++) {
            DatasetChangeListener listener = listeners.get(i);
            String key = i + ":" + jobName;
            if (queued.add(key)) {
                executor.execute(() -> {
                    queued.remove(key);
                    try {
                        listener.datasetChanged(jobName, day);
                    } catch (RuntimeException e) {
                        log.warn("dataset change listener failed job_name={} day={} reason={}",
                                jobName, day, e.getClass().getSimpleName());
                    }
                });
            }
        }
    }

    /** Waits for queued calls (a one-shot jobs run must not exit before its last refresh). */
    @Override
    public void close() {
        if (executor instanceof ExecutorService service) {
            service.shutdown();
            try {
                if (!service.awaitTermination(DRAIN_SECONDS, TimeUnit.SECONDS)) {
                    log.warn("dataset change listeners still running after {}s, dropped", DRAIN_SECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
