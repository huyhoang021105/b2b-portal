package com.company.report.unit;

import com.company.report.shared.adapter.out.AsyncDatasetChangeDispatcher;
import com.company.report.shared.application.port.DatasetChangeListener;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class AsyncDatasetChangeDispatcherTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 10);

    @Test
    @DisplayName("a failing listener does not stop the others")
    void failuresAreIsolated() {
        List<Runnable> queue = new ArrayList<>();
        AtomicInteger heard = new AtomicInteger();
        DatasetChangeListener broken = (job, day) -> { throw new IllegalStateException("refresh failed"); };
        AsyncDatasetChangeDispatcher dispatcher =
                new AsyncDatasetChangeDispatcher(List.of(broken, (job, day) -> heard.incrementAndGet()), queue::add);

        dispatcher.datasetChanged("fleet_daily_rollup", DAY);
        queue.forEach(Runnable::run);

        assertEquals(1, heard.get());
    }

    @Test
    @DisplayName("changes announced before a queued call starts are coalesced; one after it starts queues again")
    void coalescesQueuedCalls() {
        List<Runnable> queue = new ArrayList<>();
        AtomicInteger heard = new AtomicInteger();
        AsyncDatasetChangeDispatcher dispatcher =
                new AsyncDatasetChangeDispatcher(List.of((job, day) -> heard.incrementAndGet()), queue::add);

        for (int i = 0; i < 30; i++) {
            dispatcher.datasetChanged("fleet_daily_rollup", DAY.plusDays(i));
        }
        dispatcher.datasetChanged("org_daily_snapshot", DAY);
        assertEquals(2, queue.size(), "one per job while queued");

        queue.remove(0).run();
        dispatcher.datasetChanged("fleet_daily_rollup", DAY);
        assertEquals(2, queue.size());
        assertEquals(1, heard.get());
    }

    @Test
    @DisplayName("listeners run off the caller's thread, and close waits for queued work")
    void runsOnItsOwnThreadAndDrainsOnClose() {
        AtomicReference<Thread> ranOn = new AtomicReference<>();
        AsyncDatasetChangeDispatcher dispatcher = new AsyncDatasetChangeDispatcher(List.of((job, day) -> {
            sleep();
            ranOn.set(Thread.currentThread());
        }), Executors.newSingleThreadExecutor());

        dispatcher.datasetChanged("fleet_daily_rollup", DAY);
        dispatcher.close();

        assertNotEquals(null, ranOn.get());
        assertNotEquals(Thread.currentThread(), ranOn.get());
    }

    private static void sleep() {
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
