package com.company.report.shared.application;

public class OperationsUnavailableException extends RuntimeException {
    public OperationsUnavailableException() { super("operation requires PostgreSQL and enabled job beans"); }
    public OperationsUnavailableException(String message) { super(message); }
}
