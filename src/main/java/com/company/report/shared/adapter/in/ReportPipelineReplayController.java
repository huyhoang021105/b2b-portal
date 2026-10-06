package com.company.report.shared.adapter.in;

import com.company.report.shared.application.OperationsUnavailableException;
import com.company.report.shared.application.port.ReportPipeline;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import com.company.report.shared.adapter.in.web.OperatorCredentialFilter;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.Map;

@RestController
public class ReportPipelineReplayController {
    public record Range(@NotNull LocalDate from, @NotNull LocalDate to) {}
    private final ObjectProvider<ReportPipeline> pipeline;
    private final boolean replayEnabled;
    public ReportPipelineReplayController(ObjectProvider<ReportPipeline> pipeline,
            @Value("${jobs.replay.enabled:false}") boolean replayEnabled) {
        this.pipeline = pipeline; this.replayEnabled = replayEnabled;
    }
    @PostMapping("/internal/jobs/pipeline/replay")
    public Map<String,Object> replay(@Valid @RequestBody Range range, HttpServletRequest request) {
        OperatorCredentialFilter.requireActor(request,false);
        if (!replayEnabled) throw new OperationsUnavailableException();
        ReportPipeline enabled = pipeline.getIfAvailable();
        if (enabled == null) throw new OperationsUnavailableException();
        enabled.run(range.from(),range.to());
        return Map.of("status","SUCCESS","from",range.from(),"to",range.to());
    }
}
