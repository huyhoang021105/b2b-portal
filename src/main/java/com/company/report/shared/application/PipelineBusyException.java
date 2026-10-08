package com.company.report.shared.application;

public class PipelineBusyException extends RuntimeException {
    public PipelineBusyException(String message) { super(message); }
    public PipelineBusyException() { super("report pipeline is already running"); }
}
