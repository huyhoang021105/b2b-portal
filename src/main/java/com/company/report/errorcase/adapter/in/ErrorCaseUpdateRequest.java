package com.company.report.errorcase.adapter.in;

import com.company.report.errorcase.domain.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.util.UUID;

public class ErrorCaseUpdateRequest {
    @NotNull private ErrorCaseStatus status;
    @Size(max = 100) private String assignee;
    @Size(max = 4000) private String note;
    private boolean assigneeSpecified, noteSpecified;
    public ErrorCaseStatus getStatus() { return status; }
    public void setStatus(ErrorCaseStatus status) { this.status = status; }
    @JsonProperty("assignee_user_id") public void setAssignee(String value) { assignee = value; assigneeSpecified = true; }
    @JsonProperty("resolution_note") public void setNote(String value) { note = value; noteSpecified = true; }
    public ErrorCaseChange command(UUID request, String actor, String trace) {
        return new ErrorCaseChange(status, assigneeSpecified, assignee, noteSpecified, note, request, actor, trace);
    }
}
