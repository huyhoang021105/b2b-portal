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
                    .replace("${day:sqlstring}","'"+day+"'").replace("${scope:sqlstring}","'"+scope+"'");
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
                    INSERT INTO ops.error_case(id,fingerprint,source,component,error_category,error_code,title,severity,status,tenant_path)
                    VALUES (?,?,'TEST','relay','DATA','failure','fixture','P2',?,?::ltree)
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
            var latency=reader.queryForList(query("ops_error_action_list",4)).get(0);
            assertEquals(20.0,((Number)latency.get("p50")).doubleValue()); assertEquals(29.0,((Number)latency.get("p95")).doubleValue());
            var timeout=reader.queryForList(query("ops_error_action_list",5)).get(1);
            assertEquals(1L,timeout.get("timeout_count")); assertEquals(1L,timeout.get("error_count"));
            assertEquals(1,reader.queryForObject(query("ops_error_action_list",1),Integer.class));
            assertEquals(1,reader.queryForList(query("ops_error_action_list",7)).size());
            assertEquals(3,reader.queryForList(query("ops_error_action_list",6)).size());
            // The next day's low SoH and other tenant's latency must not contaminate selected D/scope.
            for (String name:List.of("fleet_overview","telemetry_battery_health","ops_error_action_list")) {
                var d=dashboard(name); assertEquals("Asia/Ho_Chi_Minh",d.get("timezone").asText());
                for (var panel:d.get("panels")) reader.queryForList(query(name,panel.get("id").asInt()));
                for (var variable:d.get("templating").get("list")) reader.queryForList(variable.get("query").asText());
            }
            assertNull(reader.queryForObject(query("ops_error_action_list",2).replace(day,"2026-09-24"),BigDecimal.class));
            jdbc.update("UPDATE rpt.telemetry_daily_rollup SET reporting_rate=NULL,avg_soh_pct=NULL WHERE scope_path=?::ltree",scope);
            assertNull(reader.queryForObject(query("telemetry_battery_health",1),BigDecimal.class));
            assertNull(reader.queryForObject(query("telemetry_battery_health",2),BigDecimal.class));
        }
    }
}
