package com.company.report.dataexport.adapter.out;

import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.shared.ScopePath;
import com.company.report.shared.application.DatasetVersion;
import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import com.company.report.telemetry.adapter.out.PostgresTelemetryDayQueryAdapter;
import com.company.report.telemetry.domain.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.file.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.io.*;
import java.security.*;

/** Bound, authenticated export; scope/rows/version/lineage share one database snapshot. */
public class TelemetryParquetExporter {
    public static final int MAX_ROWS=100000;
    public static final long MAX_BYTES=64L*1024*1024;
    private final JdbcTemplate jdbc;
    private final ReportAccessService access;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    public TelemetryParquetExporter(JdbcTemplate jdbc,ReportAccessService access,ObjectMapper json) {
        this.jdbc=jdbc;this.access=access;this.json=json.copy().disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.setReadOnly(true);tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);tx.setTimeout(60);
    }
    @com.fasterxml.jackson.databind.annotation.JsonNaming(com.fasterxml.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record Manifest(String dataset,LocalDate date,String scope,boolean includeDescendants,long rows,
            long revision,Instant dataAsOf,Map<String,Long> sourceRevisions,List<String> jobRunIds,
            String file,String sha256) {}
    private record Column(String name,String type) {}
    private static final List<Column> VEHICLES=List.of(new Column("snapshot_date","DATE"),new Column("vehicle_id","BIGINT"),
        new Column("owning_tenant_path","VARCHAR"),new Column("telemetry_revision","INTEGER"),new Column("data_status","VARCHAR"),
        new Column("odo_end_km","DOUBLE"),new Column("soh_pct_last","DOUBLE"),new Column("cell_temp_max_c","DOUBLE"),
        new Column("silent_hours","DOUBLE"),new Column("job_run_id","VARCHAR"));
    private static final List<Column> DAILY=List.of(new Column("snapshot_date","DATE"),new Column("scope_path","VARCHAR"),
        new Column("vehicles_total","BIGINT"),new Column("vehicles_reporting","BIGINT"),new Column("vehicles_silent","BIGINT"),
        new Column("vehicles_missing","BIGINT"),new Column("reporting_rate","DECIMAL(9,4)"),new Column("avg_soh_pct","DOUBLE"),
        new Column("vehicles_soh_below_80","BIGINT"),new Column("vehicles_temp_alert","BIGINT"));
    public Manifest export(String dataset,long caller,ScopePath scope,LocalDate day,Path directory) {
        if(!Set.of("telemetry_daily_snapshot","telemetry_daily_rollup").contains(dataset))
            throw new IllegalArgumentException("unsupported telemetry export dataset");
        String base=dataset+"_"+day+"_"+scope+"_"+UUID.randomUUID();
        Path dir=directory.toAbsolutePath(),tmp=dir.resolve(base+".parquet.tmp"),file=dir.resolve(base+".parquet");
        Path manifestTmp=dir.resolve(base+".manifest.json.tmp"),manifest=dir.resolve(base+".manifest.json");
        try {
            Files.createDirectories(dir);
            Manifest result=tx.execute(ignored->write(dataset,caller,scope,day,tmp,file));
            if(Files.size(tmp)>MAX_BYTES) throw new IllegalArgumentException("Parquet exceeds 64 MiB");
            var body=json.valueToTree(result);
            ((com.fasterxml.jackson.databind.node.ObjectNode)body).set("columns",json.valueToTree(dataset.endsWith("snapshot")?VEHICLES:DAILY));
            json.writerWithDefaultPrettyPrinter().writeValue(manifestTmp.toFile(),body);
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE);
            try { Files.move(manifestTmp,manifest,StandardCopyOption.ATOMIC_MOVE); }
            catch(IOException ex) { Files.deleteIfExists(file);throw ex; }
            return result;
        } catch(IOException ex) { throw new UncheckedIOException(ex); }
        finally {try{Files.deleteIfExists(tmp);Files.deleteIfExists(manifestTmp);}catch(IOException ignored){}}
    }
    private Manifest write(String dataset,long caller,ScopePath scope,LocalDate day,Path tmp,Path file) {
        jdbc.execute("SET LOCAL statement_timeout='5s'");
        var filter=access.filterFor(caller,scope);
        var versions=new PostgresDatasetVersionReader(jdbc);
        var fleet=versions.current("fleet_vehicle_snapshot",day,day);
        var telem=versions.current("telemetry_daily_snapshot",day,day);
        if(fleet.rebuilding()||telem.rebuilding()||fleet.revision()==0||telem.revision()==0)
            throw new IllegalStateException("export requires committed Fleet and Telemetry datasets, no running rebuild");
        var query=new TelemetryDayQuery(day,filter);
        var adapter=new PostgresTelemetryDayQueryAdapter(jdbc,5);
        var columns=dataset.endsWith("snapshot")?VEHICLES:DAILY;
        Set<String> lineage=new TreeSet<>();long count=0;
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(55);
        try(Connection duck=DriverManager.getConnection("jdbc:duckdb:");Statement ddl=duck.createStatement()) {
            ddl.execute("CREATE TABLE export ("+columns.stream().map(c->c.name()+" "+c.type()).collect(java.util.stream.Collectors.joining(","))+")");
            try(PreparedStatement add=duck.prepareStatement("INSERT INTO export VALUES ("+String.join(",",Collections.nCopies(columns.size(),"?"))+")")) {
                if(dataset.endsWith("snapshot")) {
                    Long after=null;
                    while(true) {
                        var rows=adapter.vehicles(query,null,after,200);
                        for(var v:rows) {
                            if(++count>MAX_ROWS) throw new IllegalArgumentException("Parquet exceeds 100000 vehicles");
                            bind(add,day,v.vehicleId(),v.owningTenantPath().toString(),v.telemetryRevision(),v.dataStatus().name(),
                                v.odoEndKm(),v.sohPctLast(),v.cellTempMaxC(),v.silentHours(),v.jobRunId()==null?null:v.jobRunId().toString());
                            add.addBatch();if(v.jobRunId()!=null)lineage.add(v.jobRunId().toString());
                        }
                        add.executeBatch();
                        if(System.nanoTime()>deadline)throw new IllegalStateException("Parquet export exceeded 55 seconds");
                        if(rows.size()<200)break;
                        after=rows.get(rows.size()-1).vehicleId();
                    }
                } else {
                    var d=adapter.daily(query);count=1;
                    bind(add,day,scope.toString(),d.vehiclesTotal(),d.vehiclesReporting(),d.vehiclesSilent(),d.vehiclesMissing(),
                            d.reportingRate()==null?null:d.reportingRate().value(),d.avgSohPct(),d.vehiclesSohBelow80(),d.vehiclesTempAlert());
                    add.executeUpdate();
                    // Lineage is restricted by both Fleet and Telemetry effective scope.
                    for(var v:adapter.vehicles(query,null,null,201))if(v.jobRunId()!=null)lineage.add(v.jobRunId().toString());
                }
            }
            String op=filter.includeDescendants()?"<@":"=";
            lineage.addAll(jdbc.queryForList("SELECT DISTINCT job_run_id::text FROM rpt.vehicle_daily_snapshot "
                    +"WHERE snapshot_date=? AND owning_tenant_path "+op+" ?::ltree AND job_run_id IS NOT NULL",String.class,day,scope.toString()));
            // Collect all telemetry lineage for a rollup, not just a bounded first page.
            if(dataset.endsWith("rollup")) lineage.addAll(jdbc.queryForList("""
                WITH latest AS (SELECT DISTINCT ON(vehicle_id) vehicle_id,owning_tenant_path,job_run_id
                  FROM rpt.telemetry_daily_snapshot WHERE snapshot_date=? ORDER BY vehicle_id,revision DESC)
                SELECT DISTINCT t.job_run_id::text FROM latest t JOIN rpt.vehicle_daily_snapshot v
                  ON v.vehicle_id=t.vehicle_id AND v.snapshot_date=?
                WHERE t.owning_tenant_path %s ?::ltree AND v.owning_tenant_path %s ?::ltree AND t.job_run_id IS NOT NULL
                """.formatted(op,op),String.class,day,day,scope.toString(),scope.toString()));
            ddl.execute("COPY export TO '"+tmp.toString().replace("'","''")+"' (FORMAT PARQUET, COMPRESSION ZSTD)");
            if(System.nanoTime()>deadline)throw new IllegalStateException("Parquet export exceeded 55 seconds");
            Instant watermark=fleet.committedAt().isAfter(telem.committedAt())?fleet.committedAt():telem.committedAt();
            return new Manifest(dataset,day,scope.toString(),filter.includeDescendants(),count,
                    Math.addExact(fleet.revision(),telem.revision()),watermark,Map.of("fleet_vehicle_snapshot",fleet.revision(),
                    "telemetry_daily_snapshot",telem.revision()),List.copyOf(lineage),file.getFileName().toString(),sha256(tmp));
        } catch(SQLException ex) {throw new IllegalStateException("Telemetry Parquet export failed",ex);}
    }
    private static void bind(PreparedStatement add,Object... values) throws SQLException {
        for(int i=0;i<values.length;i++) {
            Object value=values[i];
            if(value instanceof LocalDate d) value=java.sql.Date.valueOf(d);
            add.setObject(i+1,value);
        }
    }
    private static String sha256(Path file) {
        try(var in=new DigestInputStream(Files.newInputStream(file),MessageDigest.getInstance("SHA-256"))) {
            in.transferTo(OutputStream.nullOutputStream());return HexFormat.of().formatHex(in.getMessageDigest().digest());
        } catch(IOException ex){throw new UncheckedIOException(ex);}catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
}
