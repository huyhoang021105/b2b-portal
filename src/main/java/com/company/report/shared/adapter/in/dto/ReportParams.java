package com.company.report.shared.adapter.in.dto;

/** Request parameter rules shared by the J1 report endpoints (decision 006 section 1: ltree labels). */
public final class ReportParams {

    /** Lowercase ltree labels, 1-64 chars each, at most 8 levels. */
    public static final String SCOPE_PATH_REGEX = "^[a-z0-9_]{1,64}(\\.[a-z0-9_]{1,64}){0,7}$";
    public static final String SCOPE_PATH_MESSAGE = "scope_path must be lowercase dot-separated labels, e.g. vn.xanh_ha_noi";

    private ReportParams() {
    }
}
