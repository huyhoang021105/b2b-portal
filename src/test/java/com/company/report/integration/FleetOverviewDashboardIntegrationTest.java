package com.company.report.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The J1 Grafana dashboard (fleet_overview.json) run against PostgreSQL: the four top bars show vehicle
 * counts whose length is the share of the direct parent, the trend is one point
 * per day of the 30-day window, and every column a reader sees has a natural-language label.
 */
@Testcontainers
class FleetOverviewDashboardIntegrationTest {

    private static final String DAY = "2026-09-22";
    private static final int TOTAL = 1;
    private static final int STATUS_BARS = 2;
    private static final int DRIVER_BARS = 3;
    private static final int OVER_7D = 4;
    private static final int TREND = 7;
    private static final int SCOPE_TABLE = 8;
    private static final List<Integer> TOP_ROW = List.of(TOTAL, STATUS_BARS, DRIVER_BARS, OVER_7D);
    /** A raw database name such as total_vehicles, or the generic "value" alias. */
    private static final Pattern TECHNICAL_NAME = Pattern.compile("^([a-z0-9]+(_[a-z0-9]+)+|value)$");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static JsonNode dashboard;

    @BeforeAll
    static void seedRollup() throws IOException {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        dashboard = MockFleetEvents.JSON.readTree(Path.of("grafana/provisioning/dashboards/fleet_overview.json").toFile());
        // Rollups are cumulative: a parent counts its own vehicles plus every child's.
        rollup(DAY, "vn", 100, 80, 20, 2);
        rollup(DAY, "vn.xanh_ha_noi", 10, 6, 4, 2);
        rollup(DAY, "vn.xanh_ha_noi.cau_giay", 6, 3, 3, 0);
        rollup(DAY, "vn.xanh_ha_noi.long_bien", 3, 3, 0, 0);
        rollup(DAY, "vn.gsm_sai_gon", 20, 20, 0, 0);
        rollup(DAY, "vn.gsm_sai_gon.quan_1", 0, 0, 0, 0);
        rollup(DAY, "vn.gsm_sai_gon.quan_7", 0, 0, 0, 0);
        rollup("2026-09-21", "vn.xanh_ha_noi", 9, 5, 4, 2);
        rollup("2026-08-24", "vn.xanh_ha_noi", 7, 3, 4, 2);
    }

    @Test
    @DisplayName("bars show the real vehicle counts of the selected scope")
    void barValuesAreCounts() {
        assertEquals(List.of(Map.of("Tổng số xe", 6)), rows(TOTAL, 0, "vn.xanh_ha_noi.cau_giay"));
        assertEquals(List.of(Map.of("Đang hoạt động", 6, "Đang bảo dưỡng", 0, "Ngừng sử dụng", 0)),
                rows(STATUS_BARS, 0, "vn.xanh_ha_noi.cau_giay"));
        assertEquals(List.of(Map.of("Đã có tài xế", 80, "Chưa có tài xế", 20)), rows(DRIVER_BARS, 0, "vn"));
        assertEquals(List.of(Map.of("Chưa có tài xế quá 7 ngày", 2)), rows(OVER_7D, 0, "vn.xanh_ha_noi"));
    }

    @Test
    @DisplayName("each bar's max is the same metric of the direct parent, so its length is the share of the parent")
    void barMaxIsTheParentValue() {
        assertEquals(List.of(Map.of("Đơn vị cha: Tổng số xe", 10)), rows(TOTAL, 1, "vn.xanh_ha_noi.cau_giay"));
        assertEquals(List.of(Map.of("Đơn vị cha: Tổng số xe", 100)), rows(TOTAL, 1, "vn.xanh_ha_noi"));
        assertEquals(List.of(Map.of("Đơn vị cha: Đang hoạt động", 10)), rows(STATUS_BARS, 1, "vn.xanh_ha_noi.cau_giay"));
        assertEquals(List.of(Map.of("Đơn vị cha: Chưa có tài xế", 20)), rows(DRIVER_BARS, 2, "vn.xanh_ha_noi"));
        assertEquals(List.of(Map.of("Đơn vị cha: Chưa có tài xế quá 7 ngày", 2)), rows(OVER_7D, 1, "vn.xanh_ha_noi.cau_giay"));
    }

    @Test
    @DisplayName("Viet Nam has no parent, so no bar gets a parent max")
    void rootHasNoParentMax() {
        for (int id : TOP_ROW) {
            var targets = panel(id).get("targets");
            for (int i = 1; i < targets.size(); i++) {
                assertTrue(rows(id, i, "vn").isEmpty(), "panel " + id + " target " + i);
            }
        }
    }

    @Test
    @DisplayName("every parent query sets the max of exactly the bar with the same metric")
    void transformationsMapParentToItsBar() {
        for (int id : TOP_ROW) {
            var panel = panel(id);
            assertEquals("bargauge", panel.get("type").asText());
            var targets = panel.get("targets");
            var transformations = panel.get("transformations");
            assertEquals(targets.size() - 1, transformations.size());
            for (int i = 1; i < targets.size(); i++) {
                var options = transformations.get(i - 1).get("options");
                String parentColumn = columns(sql(targets.get(i), "vn.xanh_ha_noi")).get(0);
                assertEquals("configFromData", transformations.get(i - 1).get("id").asText());
                assertEquals(targets.get(i).get("refId").asText(), options.get("configRefId").asText());
                assertEquals(parentColumn, options.get("mappings").get(0).get("fieldName").asText());
                assertEquals("max", options.get("mappings").get(0).get("handlerKey").asText());
                assertEquals("Đơn vị cha: " + options.get("applyTo").get("options").asText(), parentColumn);
            }
        }
    }

    @Test
    @DisplayName("scope table shows each row's share of its direct parent")
    void scopeTableShareOfParent() {
        var table = rows(SCOPE_TABLE, 0, "vn.xanh_ha_noi");

        assertEquals("Xanh Ha Noi", table.get(0).get("Đơn vị"));
        assertEquals(10.0, ((Number) table.get(0).get("% xe so với đơn vị cha")).doubleValue());
        assertEquals("— Cau Giay", table.get(1).get("Đơn vị"));
        assertEquals(60.0, ((Number) table.get(1).get("% xe so với đơn vị cha")).doubleValue());
    }

    @Test
    @DisplayName("trend is a line chart with every day of the window, missing days left empty")
    void trendHasThirtyDailyPoints() {
        assertEquals("trend", panel(TREND).get("type").asText());

        var points = rows(TREND, 0, "vn.xanh_ha_noi");

        assertEquals(30, points.size());
        assertEquals(epochMillis("2026-08-24"), ((Number) points.get(0).get("Ngày")).longValue());
        assertEquals(7, points.get(0).get("Tổng số xe"));
        assertNull(points.get(1).get("Tổng số xe"));
        assertEquals(9, points.get(28).get("Tổng số xe"));
        assertEquals(epochMillis(DAY), ((Number) points.get(29).get("Ngày")).longValue());
        assertEquals(10, points.get(29).get("Tổng số xe"));
    }

    @Test
    @DisplayName("time picker is hidden because every panel follows the report day variable")
    void timePickerIsHidden() {
        assertTrue(dashboard.get("timepicker").get("hidden").asBoolean());
        for (var panel : dashboard.get("panels")) {
            for (var target : panel.get("targets")) {
                assertTrue(target.get("rawSql").asText().contains("${day:sqlstring}"), panel.get("title").asText());
            }
        }
    }

    @Test
    @DisplayName("no panel shows a raw database column name")
    void everyColumnHasANaturalLanguageLabel() {
        var technical = new ArrayList<String>();
        for (var panel : dashboard.get("panels")) {
            for (var target : panel.get("targets")) {
                for (String column : columns(sql(target, "vn.xanh_ha_noi"))) {
                    if (TECHNICAL_NAME.matcher(column).matches()) {
                        technical.add(panel.get("title").asText() + ": " + column);
                    }
                }
            }
        }
        assertTrue(technical.isEmpty(), "technical column names: " + technical);
    }

    /** All vehicles are operational; vehicles must equal assigned + unassigned (table check). */
    private static void rollup(String day, String scope, int vehicles, int assigned, int unassigned, int over7d) {
        jdbc.update("""
                INSERT INTO rpt.fleet_daily_rollup(snapshot_date, scope_path, total_vehicles, operational_count,
                    maintenance_count, retired_count, assigned_count, unassigned_count, unassigned_over_7d,
                    total_drivers, drivers_active, drivers_unassigned)
                VALUES (CAST(? AS date), CAST(? AS ltree), ?, ?, 0, 0, ?, ?, ?, 0, 0, 0)
                """, day, scope, vehicles, vehicles, assigned, unassigned, over7d);
    }

    private static JsonNode panel(int id) {
        for (var panel : dashboard.get("panels")) {
            if (panel.get("id").asInt() == id) {
                return panel;
            }
        }
        throw new IllegalArgumentException("missing panel " + id);
    }

    /** The target SQL with the Grafana variables replaced the way ${var:sqlstring} quotes them. */
    private static String sql(JsonNode target, String scope) {
        return target.get("rawSql").asText()
                .replace("${day:sqlstring}", "'" + DAY + "'")
                .replace("${scope:sqlstring}", "'" + scope + "'");
    }

    private static List<Map<String, Object>> rows(int panelId, int target, String scope) {
        return jdbc.queryForList(sql(panel(panelId).get("targets").get(target), scope));
    }

    private static List<String> columns(String sql) {
        return jdbc.query(sql, rs -> {
            var meta = rs.getMetaData();
            var names = new ArrayList<String>();
            for (int i = 1; i <= meta.getColumnCount(); i++) {
                names.add(meta.getColumnLabel(i));
            }
            return names;
        });
    }

    private static long epochMillis(String day) {
        return LocalDate.parse(day).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
    }
}
