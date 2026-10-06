package com.company.report.errorcase.domain;

public class CaseNotFoundException extends RuntimeException {
    public CaseNotFoundException() { super("error case was not found"); }
}
