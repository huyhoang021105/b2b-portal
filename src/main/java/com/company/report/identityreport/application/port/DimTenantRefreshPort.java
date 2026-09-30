package com.company.report.identityreport.application.port;

public interface DimTenantRefreshPort {

    /**
     * Upserts every source tenant into {@code rpt.dim_tenant} (SCD type 1) and returns the number
     * of dim rows inserted or changed. Rows that already match the source are not rewritten.
     */
    int refreshFromSource();
}
