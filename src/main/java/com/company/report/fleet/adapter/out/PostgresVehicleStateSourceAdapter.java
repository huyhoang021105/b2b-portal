package com.company.report.fleet.adapter.out;

import com.company.report.fleet.application.port.VehicleStateSourcePort;
import com.company.report.fleet.domain.VehicleState;
import com.company.report.fleet.domain.VehicleStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Reads the vehicle states of one day from ops.ingest_event (decision 008 D1, decision 007 section 3).
 * Native SQL, bound parameters only.
 */
public class PostgresVehicleStateSourceAdapter implements VehicleStateSourcePort {

    private static final String SQL = """
            WITH last_event AS (
                -- Last valid event per vehicle before (D+1) 00:00 +07. Unknown statuses are dropped BEFORE
                -- picking the last one, so a bad event never hides the valid state before it.
                -- Same occurred_at: the larger event_id wins (uuid order = its lowercase text order).
                SELECT DISTINCT ON (CAST(e.payload->>'vehicle_id' AS bigint))
                       CAST(e.payload->>'vehicle_id' AS bigint) AS vehicle_id,
                       e.tenant_path,
                       e.payload
                FROM ops.ingest_event e
                WHERE e.event_type = 'vehicle.state.changed'
                  AND e.occurred_at < CAST(CAST(:day AS date) + 1 AS timestamp) AT TIME ZONE 'Asia/Ho_Chi_Minh'
                  AND e.payload->>'status' IN ('OPERATIONAL', 'MAINTENANCE', 'RETIRED')
                ORDER BY CAST(e.payload->>'vehicle_id' AS bigint), e.occurred_at DESC, e.event_id DESC
            )
            SELECT l.vehicle_id,
                   t.tenant_id                                    AS owning_tenant_id,
                   t.country_code,
                   CAST(l.tenant_path AS text)                    AS owning_tenant_path,
                   CAST(br.tenant_path AS text)                   AS branch_path,
                   CAST(l.payload->>'organization_id' AS bigint)  AS organization_id,
                   o.display_name                                 AS org_display_name,
                   l.payload->>'vin'                              AS vin,
                   l.payload->>'license_plate'                    AS license_plate,
                   l.payload->>'model_code'                       AS model_code,
                   l.payload->>'status'                           AS status,
                   l.payload->>'status_reason'                    AS status_reason,
                   l.payload->>'lock_state'                       AS lock_state,
                   l.payload->>'sync_status'                      AS sync_status,
                   CAST(l.payload->>'driver_id' AS bigint)        AS driver_id,
                   d.full_name                                    AS driver_display
            FROM last_event l
            LEFT JOIN rpt.dim_tenant t ON t.tenant_path = l.tenant_path
            -- branch_path: nearest ancestor-or-self with org_unit_type BRANCH, NULL above any branch.
            LEFT JOIN LATERAL (
                SELECT b.tenant_path
                FROM rpt.dim_tenant b
                WHERE b.org_unit_type = 'BRANCH' AND l.tenant_path <@ b.tenant_path
                ORDER BY nlevel(b.tenant_path) DESC
                LIMIT 1
            ) br ON TRUE
            LEFT JOIN identity.organization o ON o.id = CAST(l.payload->>'organization_id' AS bigint)
            LEFT JOIN biz.driver d ON d.id = CAST(l.payload->>'driver_id' AS bigint)
            -- Deleted before day D started: gone. Deleted during D: still in D's snapshot.
            WHERE l.payload->>'deleted_at' IS NULL
               OR CAST(l.payload->>'deleted_at' AS timestamptz)
                  >= CAST(CAST(:day AS date) AS timestamp) AT TIME ZONE 'Asia/Ho_Chi_Minh'
            ORDER BY l.vehicle_id
            """;

    private static final RowMapper<VehicleState> MAPPER = (rs, rowNum) -> {
        long vehicleId = rs.getLong("vehicle_id");
        Long owningTenantId = rs.getObject("owning_tenant_id", Long.class);
        if (owningTenantId == null) {
            // Fail the job instead of skipping: a silently missing vehicle would make the J1 and J2
            // rollups disagree with no trace (decision 008, Phase 3).
            throw new IllegalStateException("vehicle " + vehicleId + ": tenant_path is not in rpt.dim_tenant");
        }
        return new VehicleState(
                vehicleId,
                rs.getString("country_code"),
                rs.getObject("organization_id", Long.class),
                owningTenantId,
                rs.getString("owning_tenant_path"),
                rs.getString("branch_path"),
                rs.getString("vin"),
                rs.getString("license_plate"),
                rs.getString("model_code"),
                rs.getString("org_display_name"),
                VehicleStatus.valueOf(rs.getString("status")),
                rs.getString("status_reason"),
                rs.getString("lock_state"),
                rs.getString("sync_status"),
                rs.getObject("driver_id", Long.class),
                rs.getString("driver_display"));
    };

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresVehicleStateSourceAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbcTemplate);
    }

    @Override
    public List<VehicleState> statesAt(LocalDate day) {
        return jdbc.query(SQL, new MapSqlParameterSource("day", Objects.requireNonNull(day, "day")), MAPPER);
    }
}
