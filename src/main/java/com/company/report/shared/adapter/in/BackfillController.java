package com.company.report.shared.adapter.in;

import com.company.report.shared.application.OperationsUnavailableException;
import com.company.report.shared.application.port.BackfillUseCase;
import com.company.report.shared.adapter.in.web.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.*;

@RestController
public class BackfillController {
    private final ObjectProvider<BackfillUseCase> backfill;
    private final boolean enabled;
    public BackfillController(ObjectProvider<BackfillUseCase> backfill,
            @org.springframework.beans.factory.annotation.Value("${jobs.backfill.enabled:${jobs.replay.enabled:false}}") boolean enabled) {
        this.backfill=backfill; this.enabled=enabled;
    }
    @PostMapping("/internal/jobs/{job}/backfill")
    public BackfillUseCase.Result execute(@PathVariable String job,
            @Valid @RequestBody ReportPipelineReplayController.Range range,
            @RequestHeader("Idempotency-Key") String key,HttpServletRequest request) {
        String actor=OperatorCredentialFilter.requireActor(request,false);
        var enabled=backfill.getIfAvailable();
        if (!this.enabled || enabled==null) throw new OperationsUnavailableException();
        return enabled.execute(new BackfillUseCase.Command(job,range.from(),range.to(),key,actor,MDC.get(TraceIdFilter.MDC_KEY)));
    }
}
