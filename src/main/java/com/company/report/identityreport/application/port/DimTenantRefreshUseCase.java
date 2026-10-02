package com.company.report.identityreport.application.port;

import java.time.LocalDate;

/** Job dim_tenant_refresh: copies identity.tenant into rpt.dim_tenant. */
public interface DimTenantRefreshUseCase {

    /** @return number of rows written */
    int refresh(LocalDate runDate);
}
