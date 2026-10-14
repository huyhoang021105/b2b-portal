package com.company.report.access.domain;

/**
 * The caller lacks a write permission on the target scope (HTTP 403). The message names neither the target's
 * tenant nor the permission, so a refused caller learns nothing about where the resource belongs.
 */
public class PermissionDeniedException extends RuntimeException {

    public PermissionDeniedException() {
        super("missing write permission");
    }
}
