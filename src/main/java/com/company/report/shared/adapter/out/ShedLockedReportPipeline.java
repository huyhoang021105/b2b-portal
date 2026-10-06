package com.company.report.shared.adapter.out;

import com.company.report.shared.application.PipelineBusyException;
import com.company.report.shared.application.port.*;
import net.javacrumbs.shedlock.core.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.time.*;
import java.util.Objects;

public class ShedLockedReportPipeline implements ReportPipeline {
    public static final String LOCK_NAME = "report-write-pipeline";
    private static final Logger log = LoggerFactory.getLogger(ShedLockedReportPipeline.class);
    private final LockProvider provider;
    private final ReportPipeline delegate;
    private final JobRunRecorder recorder;
    private final Duration maximum, minimum;
    public ShedLockedReportPipeline(LockProvider provider, ReportPipeline delegate, JobRunRecorder recorder,
                                    Duration maximum, Duration minimum) {
        if (maximum.isNegative() || maximum.isZero() || minimum.isNegative() || minimum.compareTo(maximum) > 0)
            throw new IllegalArgumentException("invalid report pipeline lease");
        this.provider = provider; this.delegate = delegate; this.recorder = recorder;
        this.maximum = maximum; this.minimum = minimum;
    }
    @Override public void run(LocalDate from, LocalDate to) {
        Objects.requireNonNull(from); Objects.requireNonNull(to);
        if (from.isAfter(to) || to.toEpochDay() - from.toEpochDay() >= 30)
            throw new IllegalArgumentException("pipeline range must contain 1 to 30 days");
        SimpleLock lock = provider.lock(new LockConfiguration(Instant.now(),LOCK_NAME,maximum,minimum))
                .orElseThrow(PipelineBusyException::new);
        long start = System.nanoTime();
        try {
            var run = recorder.start("report_write_pipeline",to);
            try {
                log.info("report pipeline started run={} from={} to={}",run,from,to);
                delegate.run(from,to);
                recorder.succeed(run,Math.toIntExact(to.toEpochDay() - from.toEpochDay() + 1));
                log.info("report pipeline succeeded run={} duration_ms={}",run,(System.nanoTime() - start) / 1_000_000);
            } catch (RuntimeException ex) {
                try { recorder.fail(run,"pipeline execution failed"); }
                catch (RuntimeException loggingFailure) { ex.addSuppressed(loggingFailure); }
                throw ex;
            }
        } finally { lock.unlock(); }
    }
}
