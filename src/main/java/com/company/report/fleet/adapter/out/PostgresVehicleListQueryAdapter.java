package com.company.report.fleet.adapter.out;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.fleet.application.port.VehicleListQueryPort;
import com.company.report.fleet.domain.VehicleCursor;
import com.company.report.fleet.domain.VehicleListItem;
import com.company.report.fleet.domain.VehicleSort;
import com.company.report.fleet.domain.VehicleStatus;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * {@link VehicleListQueryPort} on rpt.vehicle_daily_snapshot (partition pruned by snapshot_date). The statement
 * is assembled only from the constants below, picked by the access filter and the sort enum; request values are
 * bound parameters. Keyset paging: "after the last row" instead of OFFSET, so deep pages stay cheap and a row
 * cannot be skipped or repeated between pages.
 */
public class PostgresVehicleListQueryAdapter implements VehicleListQueryPort {

    private static final String SELECT = """
            SELECT vehicle_id, vin, license_plate, status, CAST(owning_tenant_path AS text) AS owning,
                   CAST(branch_path AS text) AS branch, driver_id, unassigned_days, is_new, status_changed
            FROM rpt.vehicle_daily_snapshot
            WHERE snapshot_date = CAST(:day AS date)
            """;
    private static final String SCOPE_WITH_DESCENDANTS = " AND owning_tenant_path <@ CAST(:scope AS ltree)";
    private static final String SCOPE_EXACT = " AND owning_tenant_path = CAST(:scope AS ltree)";
    private static final String UNASSIGNED_OVER = " AND unassigned_days > :over";
    private static final String STATUS = " AND status = :status";

    private static final RowMapper<VehicleListItem> MAPPER = (rs, i) -> new VehicleListItem(
            rs.getLong("vehicle_id"), rs.getString("vin"), rs.getString("license_plate"),
            VehicleStatus.valueOf(rs.getString("status")), rs.getString("owning"), rs.getString("branch"),
            rs.getObject("driver_id", Long.class), rs.getInt("unassigned_days"), rs.getBoolean("is_new"),
            rs.getBoolean("status_changed"));

    private final NamedParameterJdbcTemplate jdbc;

    public PostgresVehicleListQueryAdapter(JdbcTemplate jdbcTemplate, int timeoutSeconds) {
        JdbcTemplate withTimeout = new JdbcTemplate(Objects.requireNonNull(jdbcTemplate.getDataSource()));
        withTimeout.setQueryTimeout(timeoutSeconds);
        this.jdbc = new NamedParameterJdbcTemplate(withTimeout);
    }

    @Override
    public List<VehicleListItem> page(LocalDate day, ScopeFilter filter, Integer unassignedOver, VehicleStatus status,
                                      VehicleSort sort, VehicleCursor after, int limit) {
        StringBuilder sql = new StringBuilder(SELECT)
                .append(filter.includeDescendants() ? SCOPE_WITH_DESCENDANTS : SCOPE_EXACT);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("day", day)
                .addValue("scope", filter.path().toString())
                .addValue("limit", limit);
        if (unassignedOver != null) {
            sql.append(UNASSIGNED_OVER);
            params.addValue("over", unassignedOver);
        }
        if (status != null) {
            sql.append(STATUS);
            params.addValue("status", status.name());
        }
        if (after != null) {
            sql.append(keysetAfter(sort));
            params.addValue("afterValue", after.lastSortValue()).addValue("afterId", after.lastVehicleId());
        }
        sql.append(orderBy(sort)).append(" LIMIT :limit");
        return ReportQueryTimeout.run(() -> jdbc.query(sql.toString(), params, MAPPER));
    }

    private static String keysetAfter(VehicleSort sort) {
        return switch (sort) {
            case VEHICLE_ID -> " AND vehicle_id > :afterId";
            case UNASSIGNED_DAYS ->
                    " AND (unassigned_days > :afterValue OR (unassigned_days = :afterValue AND vehicle_id > :afterId))";
            case UNASSIGNED_DAYS_DESC ->
                    " AND (unassigned_days < :afterValue OR (unassigned_days = :afterValue AND vehicle_id > :afterId))";
        };
    }

    private static String orderBy(VehicleSort sort) {
        return switch (sort) {
            case VEHICLE_ID -> " ORDER BY vehicle_id";
            case UNASSIGNED_DAYS -> " ORDER BY unassigned_days, vehicle_id";
            case UNASSIGNED_DAYS_DESC -> " ORDER BY unassigned_days DESC, vehicle_id";
        };
    }
}
