package com.company.report.unit;

import com.company.report.alerting.domain.AlertConditions;
import com.company.report.alerting.domain.AlertRule;
import com.company.report.alerting.domain.AlertState;
import com.company.report.alerting.domain.Decision;
import com.company.report.alerting.domain.Decision.Action;
import com.company.report.alerting.domain.RuleEvaluator;
import com.company.report.alerting.domain.Signal;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Replays incidents.yaml through the production code (AlertConditions + RuleEvaluator with the policies of
 * AlertRule) and measures it. Incident = a run of consecutive days labelled 1. An alert fired on a day inside
 * an incident is a true positive, any other is a false positive; an incident with no alert fired inside it
 * is missed. MTTD = days from the first incident day to the alert. Results: build/alert-metrics.json, copied
 * into docs/alerts/metrics.md.
 */
class IncidentReplayTest {

    private static final Instant DAY_0 = Instant.parse("2026-10-01T00:00:00Z");
    private static final int BASELINE_DAYS = 7;
    private static final Path OUTPUT = Path.of("build/alert-metrics.json");

    private static final List<SeriesResult> RESULTS = new ArrayList<>();

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void replayAllSeries() throws Exception {
        try (InputStream in = IncidentReplayTest.class.getResourceAsStream("/alerts/incidents.yaml")) {
            Map<String, Object> doc = new Yaml().load(in);
            for (Map<String, Object> series : (List<Map<String, Object>>) doc.get("series")) {
                RESULTS.add(replay(series));
            }
        }
        writeMetrics();
    }

    @Test
    @DisplayName("precision >= 70% and recall >= 80% on incidents.yaml (sổ tay mức Strong)")
    void meetsTargets() {
        Totals t = totals();
        assertTrue(t.precision() >= 0.70, "precision " + t.precision());
        assertTrue(t.recall() >= 0.80, "recall " + t.recall());
    }

    @Test
    @DisplayName("traps stay quiet: one-day noise, small scope, NULL baseline, NULL removed_1d, telemetry not built")
    void trapsDoNotFire() {
        for (String name : List.of("d1_one_day_noise", "d1_small_scope", "d1_missing_baseline",
                "d2_null_first_day", "d2_small_branch", "d3_telemetry_not_built")) {
            assertEquals(List.of(), result(name).fireDays(), name);
        }
    }

    @Test
    @DisplayName("known limits are reported, not hidden: gradual drift is missed, a planned retirement of 3 fires")
    void knownLimits() {
        assertEquals(List.of(), result("d1_gradual_drift").fireDays(), "median baseline follows a slow drift");
        assertEquals(List.of(3), result("d2_borderline_retirement").fireDays(), "3 removed reaches the minimum");
    }

    @Test
    @DisplayName("a relapse after recovery fires a second alert, not a duplicate of the first")
    void relapseFiresAgain() {
        assertEquals(List.of(4, 8), result("d1_relapse").fireDays());
    }

    @SuppressWarnings("unchecked")
    private static SeriesResult replay(Map<String, Object> series) {
        String name = (String) series.get("name");
        AlertRule rule = AlertRule.valueOf((String) series.get("rule"));
        List<Integer> values = (List<Integer>) series.get("values");
        List<Integer> incident = (List<Integer>) series.get("incident");

        AlertState state = AlertState.INITIAL;
        List<Integer> fireDays = new ArrayList<>();
        for (int day = 0; day < values.size(); day++) {
            Signal signal = signal(rule, series, values, day);
            Decision d = RuleEvaluator.step(rule.policy(), state, DAY_0.plus(Duration.ofDays(day)), signal);
            if (d.action() == Action.FIRE) {
                fireDays.add(day);
            }
            state = d.next();
        }
        return new SeriesResult(name, rule, incidents(incident), fireDays);
    }

    @SuppressWarnings("unchecked")
    private static Signal signal(AlertRule rule, Map<String, Object> series, List<Integer> values, int day) {
        return switch (rule) {
            case D1_UNASSIGNED_SPIKE -> AlertConditions.unassignedSpike(values.get(day),
                    values.subList(Math.max(0, day - BASELINE_DAYS), day), (Integer) series.get("vehicles"));
            case D2_REMOVED_SPIKE -> AlertConditions.removedSpike(values.get(day), (Integer) series.get("vehicles"));
            case D3_FLEET_TELEMETRY_MISMATCH -> AlertConditions.totalsMatch((Integer) series.get("fleet"),
                    values.get(day), ((List<Integer>) series.get("built")).get(day) == 1);
            default -> throw new IllegalArgumentException("incidents.yaml has no series format for " + rule);
        };
    }

    /** Runs of consecutive 1s as [first day, last day]. */
    private static List<int[]> incidents(List<Integer> labels) {
        List<int[]> runs = new ArrayList<>();
        for (int day = 0; day < labels.size(); day++) {
            if (labels.get(day) == 1 && (day == 0 || labels.get(day - 1) == 0)) {
                int end = day;
                while (end + 1 < labels.size() && labels.get(end + 1) == 1) {
                    end++;
                }
                runs.add(new int[]{day, end});
            }
        }
        return runs;
    }

    private static SeriesResult result(String name) {
        return RESULTS.stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
    }

    private static Totals totals() {
        int tp = 0;
        int fp = 0;
        int incidents = 0;
        List<Integer> delays = new ArrayList<>();
        for (SeriesResult r : RESULTS) {
            for (int fire : r.fireDays()) {
                if (r.inIncident(fire)) {
                    tp++;
                } else {
                    fp++;
                }
            }
            for (int[] incident : r.incidents()) {
                incidents++;
                r.fireDays().stream().filter(f -> f >= incident[0] && f <= incident[1]).findFirst()
                        .ifPresent(f -> delays.add(f - incident[0]));
            }
        }
        return new Totals(tp, fp, incidents, delays.size(), delays);
    }

    private static void writeMetrics() throws Exception {
        Totals t = totals();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("alerts_fired", t.tp() + t.fp());
        out.put("true_positives", t.tp());
        out.put("false_positives", t.fp());
        out.put("incidents", t.incidents());
        out.put("incidents_detected", t.detected());
        out.put("precision", round(t.precision()));
        out.put("recall", round(t.recall()));
        out.put("mttd_days_mean", round(t.delays().stream().mapToInt(Integer::intValue).average().orElse(Double.NaN)));
        out.put("mttd_days_max", t.delays().stream().mapToInt(Integer::intValue).max().orElse(-1));
        List<Map<String, Object>> perSeries = new ArrayList<>();
        for (SeriesResult r : RESULTS) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("name", r.name());
            s.put("rule", r.rule().name());
            s.put("incident_days", r.incidents().stream().map(i -> i[0] + ".." + i[1]).toList());
            s.put("fire_days", r.fireDays());
            perSeries.add(s);
        }
        out.put("series", perSeries);
        Files.createDirectories(OUTPUT.getParent());
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(OUTPUT.toFile(), out);
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    private record SeriesResult(String name, AlertRule rule, List<int[]> incidents, List<Integer> fireDays) {
        boolean inIncident(int day) {
            return incidents.stream().anyMatch(i -> day >= i[0] && day <= i[1]);
        }
    }

    private record Totals(int tp, int fp, int incidents, int detected, List<Integer> delays) {
        double precision() {
            return tp + fp == 0 ? 0 : (double) tp / (tp + fp);
        }

        double recall() {
            return incidents == 0 ? 0 : (double) detected / incidents;
        }
    }
}
