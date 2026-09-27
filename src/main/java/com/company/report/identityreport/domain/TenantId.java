package com.company.report.identityreport.domain;

/**
 * Identifier of a tenant (LTREE node), mirrors {@code rpt.dim_tenant.tenant_id} (BIGINT).
 */
public record TenantId(long value) {

    public TenantId {
        if (value <= 0) {
            throw new IllegalArgumentException("TenantId must be positive: " + value);
        }
    }
}
