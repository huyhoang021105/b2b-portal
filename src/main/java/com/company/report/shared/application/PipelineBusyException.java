package com.company.report.shared.application;

public class PipelineBusyException extends RuntimeException {
    public PipelineBusyException() { super("report pipeline is already running"); }
}
