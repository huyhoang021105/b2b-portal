package com.company.report.identityreport.adapter.out;

import com.company.report.identityreport.application.port.DimTenantRefreshPort;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * SCD type 1 upsert identity.tenant → rpt.dim_tenant in one statement.
 * <p>
 * The DO UPDATE only fires when a column really differs, so a re-run touches no row: updated_at
 * (trg_dim_tenant_touch) stays put and the returned count is 0. Dim rows are never deleted,
 * since source tenants are soft-deleted and old snapshots still reference them (decision 008).
 */
public class PostgresDimTenantRefreshAdapter implements DimTenantRefreshPort {

    private static final String SQL = """
            INSERT INTO rpt.dim_tenant (tenant_id, tenant_path, country_code, organization_id,
                                        org_unit_type, display_name, parent_tenant_id)
            SELECT id, tenant_path, country_code, organization_id,
                   org_unit_type, display_name, parent_tenant_id
            FROM identity.tenant
            ON CONFLICT (tenant_id) DO UPDATE SET
                tenant_path      = EXCLUDED.tenant_path,
                country_code     = EXCLUDED.country_code,
                organization_id  = EXCLUDED.organization_id,
                org_unit_type    = EXCLUDED.org_unit_type,
                display_name     = EXCLUDED.display_name,
                parent_tenant_id = EXCLUDED.parent_tenant_id
            WHERE (rpt.dim_tenant.tenant_path, rpt.dim_tenant.country_code, rpt.dim_tenant.organization_id,
                   rpt.dim_tenant.org_unit_type, rpt.dim_tenant.display_name, rpt.dim_tenant.parent_tenant_id)
                  IS DISTINCT FROM
                  (EXCLUDED.tenant_path, EXCLUDED.country_code, EXCLUDED.organization_id,
                   EXCLUDED.org_unit_type, EXCLUDED.display_name, EXCLUDED.parent_tenant_id)
            """;

    private final JdbcTemplate jdbc;

    public PostgresDimTenantRefreshAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int refreshFromSource() {
        return jdbc.update(SQL);
    }
}
