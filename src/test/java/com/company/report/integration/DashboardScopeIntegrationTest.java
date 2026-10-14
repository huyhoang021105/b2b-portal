package com.company.report.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.dockerjava.api.model.Network.Ipam;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.dao.DataAccessException;
import org.testcontainers.containers.*;
import java.nio.file.Path;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DashboardScopeIntegrationTest {
    private final String day="2026-09-22", scope="vn.xanh_ha_noi";
    private JsonNode dashboard(String name) throws Exception {
        return MockFleetEvents.JSON.readTree(Path.of("grafana/provisioning/dashboards/"+name+".json").toFile());
    }
    private String query(String name,int id) throws Exception {
        for (var panel:dashboard(name).get("panels")) if (panel.get("id").asInt()==id)
            return panel.get("targets").get(0).get("rawSql").asText()
                    .replace("${day:sqlstring}","'"+day+"'").replace("${scope:sqlstring}","'"+scope+"'")
                    .replace("${compare_scope:sqlstring}","'vn.gsm_sai_gon'")
                    .replace("$__timeFrom()","'2026-09-22T00:00:00+07'")
                    .replace("$__timeTo()","'2026-09-23T00:00:00+07'");
        throw new IllegalArgumentException("missing panel");
    }
    @Test void readOnlyUserExecutesScopedDashboardSqlAndCannotWrite() throws Exception {
        try (Network network=Network.builder().createNetworkCmdModifier(cmd -> cmd.withIpam(new Ipam()
                    .withConfig(new Ipam.Config().withSubnet("169.254.109.0/24")))).build();
             var db=new PostgreSQLContainer<>("postgres:15-alpine").withNetwork(network)
                    .withDatabaseName("dashboard_scope").withUsername("b2b_portal").withPassword("test")) {
            db.start(); JdbcTemplate jdbc=MockFleetEvents.migrate(db);
            for (String date:List.of(day,"2026-09-23")) for (String tenant:List.of(scope,"vn.gsm_sai_gon")) {
                int vehicles=date.equals(day) && tenant.equals(scope) ? 2 : 99;
                jdbc.update("""
                        INSERT INTO rpt.fleet_daily_rollup(snapshot_date,scope_path,total_vehicles,operational_count,
                            maintenance_count,retired_count,assigned_count,unassigned_count,unassigned_over_7d,
                            total_drivers,drivers_active,drivers_unassigned)
                        VALUES (?::date,?::ltree,?,?,0,0,0,?,0,0,0,0)
                        """,date,tenant,vehicles,vehicles,vehicles);
                jdbc.update("""
                        INSERT INTO rpt.telemetry_daily_rollup(snapshot_date,scope_path,vehicles_total,vehicles_reporting,reporting_rate,avg_soh_pct)
                        VALUES (?::date,?::ltree,?,1,?,?)
                        """,date,tenant,vehicles,new BigDecimal(vehicles==2 ? "0.50":"0.01"),vehicles==2 ? 90:1);
            }
            for (int i=0;i<4;i++) jdbc.update("""
                    INSERT INTO ops.request_log(occurred_at,country_code,tenant_path,request_id,http_method,
                        route_template,http_status,duration_ms,outcome,component)
                    VALUES (?::timestamptz,'vn',?::ltree,?,'GET',?, ?, ?, ?, ?)
                    """,i==3 ? "2026-09-23T02:00:00+07":"2026-09-22T02:00:00+07",
                    i==2 ? "vn.gsm_sai_gon" : scope+".cau_giay",UUID.randomUUID(),i%2==0 ? "/one":"/two",
                    i==1 ? 500:200,i==0 ? 10:i==1 ? 30:1000,i==1 ? "SERVER_ERROR":"SUCCESS",i%2==0 ? "fleet":"relay");
            jdbc.update("""
                    INSERT INTO ops.request_log(occurred_at,country_code,tenant_path,request_id,http_method,
                        route_template,http_status,duration_ms,outcome,component)
                    VALUES ('2026-09-22T10:00:00+07','vn',?::ltree,?,'GET','/timeout',0,100,'TIMEOUT','relay')
                    """,scope,UUID.randomUUID());
            for (String status:List.of("NEW","RESOLVED","WONT_FIX")) jdbc.update("""
                    INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,status,tenant_path,last_seen_at)
                    VALUES (?,?,'TEST','relay','DATA','failure','fixture','P2',?,?::ltree,'2026-09-22T02:00:00+07')
                    """,UUID.randomUUID().toString(),UUID.randomUUID().toString(),status,scope+".cau_giay");
            jdbc.update("""
                    INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,tenant_path)
                    VALUES ('other','other','TEST','relay','DATA','failure','fixture','P1','vn.gsm_sai_gon')
                    """);
            jdbc.execute("CREATE ROLE grafana_reader LOGIN PASSWORD 'test' NOSUPERUSER NOCREATEDB NOCREATEROLE");
            jdbc.execute("GRANT CONNECT ON DATABASE dashboard_scope TO grafana_reader");
            jdbc.execute("GRANT USAGE ON SCHEMA rpt,ops TO grafana_reader");
            jdbc.execute("GRANT SELECT ON ALL TABLES IN SCHEMA rpt,ops TO grafana_reader");
            jdbc.execute("ALTER DEFAULT PRIVILEGES FOR ROLE b2b_portal IN SCHEMA rpt,ops GRANT SELECT ON TABLES TO grafana_reader");
            var reader=new JdbcTemplate(new DriverManagerDataSource(db.getJdbcUrl(),"grafana_reader","test"));
            for (String sql:List.of("INSERT INTO rpt.telemetry_daily_rollup(snapshot_date,scope_path,vehicles_total) VALUES ('2026-09-24','vn',0)",
                    "UPDATE rpt.telemetry_daily_rollup SET reporting_rate=0",
                    "DELETE FROM ops.error_case", "CREATE TABLE rpt.forbidden(id int)")) {
                var denied=assertThrows(DataAccessException.class,() -> reader.execute(sql));
                assertEquals("42501",((SQLException)denied.getMostSpecificCause()).getSQLState());
            }
            jdbc.execute("CREATE TABLE rpt.future_report(id int)");
            jdbc.update("INSERT INTO rpt.future_report VALUES (1)");
            assertEquals(1,reader.queryForObject("SELECT id FROM rpt.future_report",Integer.class));
            assertEquals(2,reader.queryForObject(query("fleet_overview",1),Integer.class));
            assertEquals(new BigDecimal("0.50"),reader.queryForObject(query("telemetry_battery_health",1),BigDecimal.class));
            assertEquals(new BigDecimal("90.00"),reader.queryForObject(query("telemetry_battery_health",2),BigDecimal.class));
            assertEquals(1,reader.queryForList(query("telemetry_battery_health",6)).size());
            assertEquals(new BigDecimal("66.67"),reader.queryForObject(query("ops_error_action_list",2),BigDecimal.class));
            assertEquals(1,reader.queryForObject(query("ops_error_action_list",3),Integer.class));
            var hourly=reader.queryForList(query("ops_error_action_list",4));
            assertEquals(24,hourly.size()); assertNull(hourly.get(0).get("p50"));
            var latency=hourly.get(2);
            assertEquals(20.0,((Number)latency.get("p50")).doubleValue()); assertEquals(29.0,((Number)latency.get("p95")).doubleValue());
            var timeout=reader.queryForList(query("ops_error_action_list",5)).get(10);
            assertEquals(1L,timeout.get("timeout_count")); assertEquals(1L,timeout.get("error_count"));
            assertEquals(1,reader.queryForObject(query("ops_error_action_list",1),Integer.class));
            assertEquals(1,reader.queryForList(query("ops_error_action_list",7)).size());
            var statuses=reader.queryForMap(query("ops_error_action_list",6));
            assertEquals(1L,statuses.get("Mới")); assertEquals(1L,statuses.get("Đã giải quyết"));
            assertEquals(1L,statuses.get("Không xử lý")); assertEquals(0L,statuses.get("Đang xử lý"));
            // The next day's low SoH and other tenant's latency must not contaminate selected D/scope.
            for (String name:List.of("fleet_overview","telemetry_battery_health","ops_error_action_list")) {
                var d=dashboard(name); assertEquals("Asia/Ho_Chi_Minh",d.get("timezone").asText());
                for (var panel:d.get("panels")) {
                    reader.queryForList(query(name,panel.get("id").asInt()));
                    if (!name.equals("fleet_overview") && panel.get("type").asText().equals("table"))
                        reader.query(query(name,panel.get("id").asInt()),rs->{
                            for (int i=1;i<=rs.getMetaData().getColumnCount();i++) {
                                String column=rs.getMetaData().getColumnLabel(i);
                                if (!column.matches("[a-z_]+")) continue;
                                boolean translated=false;
                                for (var o:panel.at("/fieldConfig/overrides"))
                                    if (o.at("/matcher/options").asText().equals(column))
                                        for (var property:o.get("properties"))
                                            translated |= property.get("id").asText().equals("displayName");
                                assertTrue(translated,"Missing Vietnamese column label: "+column);
                            }
                            return true;
                        });
                }
                for (var variable:d.get("templating").get("list")) reader.queryForList(variable.get("query").asText());
            }
            assertNull(reader.queryForObject(query("ops_error_action_list",2).replace(day,"2026-09-24"),BigDecimal.class));
            // All panels follow the picker; exclude To exactly, include From exactly.
            String next=query("ops_error_action_list",2).replace("2026-09-23T00","2026-09-24T00").replace("2026-09-22T00","2026-09-23T00");
            assertEquals(new BigDecimal("0.00"),reader.queryForObject(next,BigDecimal.class));
            String twoDays=query("ops_error_action_list",2).replace("2026-09-23T00","2026-09-24T00");
            assertEquals(new BigDecimal("50.00"),reader.queryForObject(twoDays,BigDecimal.class));
            String untilTimeout=query("ops_error_action_list",2).replace("2026-09-23T00:00:00+07","2026-09-22T10:00:00+07");
            assertEquals(new BigDecimal("50.00"),reader.queryForObject(untilTimeout,BigDecimal.class));
            assertEquals(99,reader.queryForObject(query("telemetry_battery_health",6).replace("2026-09-23T00","2026-09-24T00"), (rs,row)->rs.getInt("vehicles_total")).intValue());
            var opsCompare=reader.queryForList(query("ops_error_action_list",8));
            assertEquals(5,opsCompare.size());
            assertEquals(new BigDecimal("75.00"),opsCompare.get(0).get("So với cha"));
            assertEquals(new BigDecimal("100.00"),opsCompare.get(1).get("So với cha"));
            assertEquals(0,((BigDecimal)opsCompare.get(1).get("Đối chiếu")).signum());
            assertEquals("vn",opsCompare.get(0).get("Đơn vị cha"));
            assertEquals(new BigDecimal("300.00"),opsCompare.get(0).get("So với đối chiếu"));
            assertNull(opsCompare.get(1).get("So với đối chiếu"));
            assertEquals("Tỷ trọng (%)",opsCompare.get(0).get("Cách so sánh"));
            assertEquals("Chênh lệch (điểm %)",opsCompare.get(2).get("Cách so sánh"));
            assertEquals(new BigDecimal("16.67"),opsCompare.get(2).get("So với cha"));
            assertEquals(new BigDecimal("66.67"),opsCompare.get(2).get("So với đối chiếu")); // A 0% reference rate is valid.
            assertEquals("Tăng/giảm (%)",opsCompare.get(3).get("Cách so sánh"));
            assertEquals(new BigDecimal("-89.25"),opsCompare.get(3).get("So với cha"));
            assertEquals(new BigDecimal("-90.70"),opsCompare.get(3).get("So với đối chiếu"));
            var rates=reader.queryForList(query("ops_error_action_list",9));
            assertEquals(new BigDecimal("50.00"),rates.get(2).get("selected_rate"));
            assertEquals(new BigDecimal("0.00"),rates.get(2).get("comparison_rate"));
            assertNull(rates.get(10).get("comparison_rate")); // No sibling samples at 10:00, not a healthy zero.
            String thirtyDays=query("ops_error_action_list",4).replace("2026-09-23T00","2026-10-22T00");
            var sparse=reader.queryForList(thirtyDays);
            assertEquals(90,sparse.size());
            assertNull(sparse.get(5).get("p95")); // Explicit empty buckets prevent a line across the missing days.
            String dailyGap=query("telemetry_battery_health",4).replace("2026-09-23T00","2026-09-25T00");
            assertEquals(3,reader.queryForList(dailyGap).size());
            assertNull(reader.queryForList(dailyGap).get(2).get("reporting"));
            jdbc.update("INSERT INTO rpt.telemetry_daily_rollup(snapshot_date,scope_path,vehicles_total,vehicles_reporting,vehicles_silent,reporting_rate,avg_soh_pct) VALUES ('2026-09-22','vn',101,2,99,0.02,80),('2026-09-22',?::ltree,1,1,0,1,90)",scope+".cau_giay");
            var telCompare=reader.queryForList(query("telemetry_battery_health",7));
            assertEquals(new BigDecimal("1.98"),telCompare.get(0).get("So với cha"));
            assertEquals(new BigDecimal("50.00"),telCompare.get(1).get("So với cha"));
            assertEquals(2,((BigDecimal)telCompare.get(0).get("Đang chọn")).intValue()); // Never sum ancestor + descendant rollups.
            assertEquals(99,((BigDecimal)telCompare.get(0).get("Đối chiếu")).intValue());
            assertEquals(new BigDecimal("2.02"),telCompare.get(0).get("So với đối chiếu"));
            assertEquals("Chênh lệch (điểm %)",telCompare.get(3).get("Cách so sánh"));
            assertEquals(new BigDecimal("48.00"),telCompare.get(3).get("So với cha"));
            assertEquals(new BigDecimal("49.00"),telCompare.get(3).get("So với đối chiếu"));
            assertEquals(new BigDecimal("10.00"),telCompare.get(4).get("So với cha"));
            assertEquals(new BigDecimal("89.00"),telCompare.get(4).get("So với đối chiếu"));
            String root=query("ops_error_action_list",8).replace("'"+scope+"'","'vn'");
            assertNull(reader.queryForList(root).get(0).get("Đơn vị cha"));
            assertNull(reader.queryForList(root).get(0).get("So với cha"));
            // On the next selected day, the parent has no row: do not borrow an older snapshot.
            String missingParent=query("telemetry_battery_health",7).replace("2026-09-23T00","2026-09-24T00");
            assertNull(reader.queryForList(missingParent).get(0).get("Giá trị cha"));
            assertNull(reader.queryForList(missingParent).get(0).get("So với cha"));
            jdbc.update("UPDATE ops.request_log SET duration_ms=0 WHERE tenant_path='vn.gsm_sai_gon'");
            assertNull(reader.queryForList(query("ops_error_action_list",8)).get(3).get("So với đối chiếu"));
            // A partial local day still has a visible point inside the chosen time range.
            String partial=query("telemetry_battery_health",4).replace("2026-09-22T00:00:00+07","2026-09-22T12:00:00+07");
            assertEquals(java.time.Instant.parse("2026-09-22T05:00:00Z"),reader.queryForObject(partial,(rs,row)->rs.getTimestamp("time").toInstant()));
            jdbc.update("UPDATE rpt.telemetry_daily_rollup SET reporting_rate=NULL,avg_soh_pct=NULL WHERE scope_path=?::ltree",scope);
            assertNull(reader.queryForObject(query("telemetry_battery_health",1),BigDecimal.class));
            assertNull(reader.queryForObject(query("telemetry_battery_health",2),BigDecimal.class));
        }
    }

    @Test void j2ChartsUseTimeSeriesAndStatusSlicesHaveStableDistinctColors() throws Exception {
        for (String name:List.of("ops_error_action_list","telemetry_battery_health")) {
            var d=dashboard(name);
            List<String> names=new ArrayList<>();
            for (var v:d.get("templating").get("list")) names.add(v.get("name").asText());
            assertEquals(List.of("scope","compare_scope"),names);
            for (var p:d.get("panels")) {
                String raw=p.get("targets").get(0).get("rawSql").asText();
                assertTrue(raw.contains("$__timeFrom()")); assertTrue(raw.contains("$__timeTo()"));
                assertFalse(raw.contains("${day:"));
                if (p.get("type").asText().equals("timeseries")) {
                    assertEquals("timeseries",p.get("type").asText());
                    assertEquals("time_series",p.get("targets").get(0).get("format").asText());
                    assertEquals("line",p.at("/fieldConfig/defaults/custom/drawStyle").asText());
                    assertEquals("always",p.at("/fieldConfig/defaults/custom/showPoints").asText());
                    assertFalse(p.at("/fieldConfig/defaults/custom/spanNulls").asBoolean());
                }
            }
        }
        var pie=dashboard("ops_error_action_list").get("panels").get(5);
        assertFalse(pie.at("/options/reduceOptions/values").asBoolean());
        assertEquals(6,pie.at("/fieldConfig/overrides").size());
        Set<String> colors=new HashSet<>();
        for (var o:pie.at("/fieldConfig/overrides")) colors.add(o.at("/properties/0/value/fixedColor").asText());
        assertEquals(6,colors.size());
    }
}
