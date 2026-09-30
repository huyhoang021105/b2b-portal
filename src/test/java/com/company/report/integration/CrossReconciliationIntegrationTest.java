package com.company.report.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cross-Reconciliation Test (J1 Fleet vs J2 Telemetry) for Week 3.
 * <p>
 * Enforces the contract from docs/plan-w3.md:
 * assert rpt.fleet_daily_rollup.total_vehicles == rpt.telemetry_daily_rollup.vehicles_total
 * across all 7 tenant scopes and all 30 days (210 entries in total).
 */
class CrossReconciliationIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static JsonNode fleetRollup;
    private static JsonNode telemetryRollup;

    @BeforeAll
    static void setUp() throws Exception {
        File fleetFile = new File("client-generator/ground_truth_fleet.json");
        File telemetryFile = new File("client-generator/ground_truth_telemetry.json");

        assertTrue(fleetFile.exists(), "ground_truth_fleet.json must exist");
        assertTrue(telemetryFile.exists(), "ground_truth_telemetry.json must exist");

        fleetRollup = MAPPER.readTree(fleetFile).path("fleet_daily_rollup");
        telemetryRollup = MAPPER.readTree(telemetryFile).path("telemetry_daily_rollup");

        assertTrue(fleetRollup.isArray(), "fleet_daily_rollup must be a JSON array");
        assertTrue(telemetryRollup.isArray(), "telemetry_daily_rollup must be a JSON array");
        assertEquals(210, fleetRollup.size(), "Fleet rollup must contain 210 entries (30 days x 7 scopes)");
        assertEquals(210, telemetryRollup.size(), "Telemetry rollup must contain 210 entries (30 days x 7 scopes)");
    }

    @Test
    @DisplayName("Assert fleet total_vehicles == telemetry vehicles_total across all 30 days and 7 scopes (210/210)")
    void testTotalVehiclesReconciliationAcrossAllScopesAndDays() {
        Map<String, Integer> fleetTotalMap = new HashMap<>();
        for (JsonNode fRow : fleetRollup) {
            String key = fRow.path("snapshot_date").asText() + "#" + fRow.path("scope_path").asText();
            int total = fRow.path("total_vehicles").asInt();
            fleetTotalMap.put(key, total);
        }

        int verifiedCount = 0;
        for (JsonNode tRow : telemetryRollup) {
            String date = tRow.path("snapshot_date").asText();
            String scope = tRow.path("scope_path").asText();
            String key = date + "#" + scope;

            assertTrue(fleetTotalMap.containsKey(key),
                    "Telemetry entry (" + key + ") must have a matching Fleet entry");

            int fleetTotal = fleetTotalMap.get(key);
            int telemetryTotal = tRow.path("vehicles_total").asInt();

            assertEquals(fleetTotal, telemetryTotal,
                    "Total vehicles mismatch on " + date + " for scope " + scope + ": fleet=" + fleetTotal + ", telemetry=" + telemetryTotal);

            verifiedCount++;
        }

        assertEquals(210, verifiedCount, "All 210 entries must be verified with zero mismatches");
    }

    @Test
    @DisplayName("Assert telemetry vehicles_reporting + vehicles_silent == vehicles_total and reporting_rate ratio")
    void testTelemetryVehicleSumAndReportingRateConsistency() {
        for (JsonNode row : telemetryRollup) {
            String date = row.path("snapshot_date").asText();
            String scope = row.path("scope_path").asText();
            int total = row.path("vehicles_total").asInt();
            int reporting = row.path("vehicles_reporting").asInt();
            int silent = row.path("vehicles_silent").asInt();

            assertEquals(total, reporting + silent,
                    "vehicles_reporting + vehicles_silent must equal vehicles_total for " + date + " " + scope);

            if (total == 0) {
                assertTrue(row.path("reporting_rate").isNull(),
                        "reporting_rate must be null when vehicles_total is 0");
            } else {
                assertFalse(row.path("reporting_rate").isNull(),
                        "reporting_rate must not be null when vehicles_total > 0");

                BigDecimal actualRate = BigDecimal.valueOf(row.path("reporting_rate").asDouble())
                        .setScale(4, RoundingMode.HALF_UP);
                BigDecimal expectedRate = BigDecimal.valueOf(reporting)
                        .divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);

                assertEquals(expectedRate, actualRate,
                        "reporting_rate ratio mismatch on " + date + " " + scope);
            }
        }
    }

    @Test
    @DisplayName("Assert scope hierarchy consistency (child branches roll up to parent region and root vn)")
    void testScopeHierarchyConsistency() {
        Map<String, Map<String, Integer>> dateToScopeTotal = new HashMap<>();
        for (JsonNode row : telemetryRollup) {
            String date = row.path("snapshot_date").asText();
            String scope = row.path("scope_path").asText();
            int total = row.path("vehicles_total").asInt();

            dateToScopeTotal.computeIfAbsent(date, d -> new HashMap<>()).put(scope, total);
        }

        for (Map.Entry<String, Map<String, Integer>> entry : dateToScopeTotal.entrySet()) {
            String date = entry.getKey();
            Map<String, Integer> scopes = entry.getValue();

            int hanoiBranchCauGiay = scopes.getOrDefault("vn.xanh_ha_noi.cau_giay", 0);
            int hanoiBranchLongBien = scopes.getOrDefault("vn.xanh_ha_noi.long_bien", 0);
            int hanoiRegion = scopes.getOrDefault("vn.xanh_ha_noi", 0);

            assertTrue(hanoiRegion >= hanoiBranchCauGiay + hanoiBranchLongBien,
                    "Ha Noi region total must be >= sum of branch totals on " + date);

            int saigonBranchQ1 = scopes.getOrDefault("vn.gsm_sai_gon.quan_1", 0);
            int saigonBranchQ7 = scopes.getOrDefault("vn.gsm_sai_gon.quan_7", 0);
            int saigonRegion = scopes.getOrDefault("vn.gsm_sai_gon", 0);

            assertTrue(saigonRegion >= saigonBranchQ1 + saigonBranchQ7,
                    "Sai Gon region total must be >= sum of branch totals on " + date);

            int rootVn = scopes.getOrDefault("vn", 0);
            assertEquals(hanoiRegion + saigonRegion, rootVn,
                    "Root scope vn total must equal sum of region totals on " + date);
        }
    }
}
