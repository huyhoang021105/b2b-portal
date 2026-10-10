package com.company.report.access.domain;

/** The caller has no active grant covering the requested scope (HTTP 403). The message names no other tenant. */
public class ScopeAccessDeniedException extends RuntimeException {

    public ScopeAccessDeniedException(String requestedScope) {
        super("no access to scope " + requestedScope);
    }
}
