package com.company.report.dataexport.adapter.out;

import com.company.report.dataexport.application.port.ParquetExportPort;
import com.company.report.dataexport.domain.ExportDataset;
import com.company.report.dataexport.domain.ExportManifest;
import com.company.report.shared.ScopePath;
import com.company.report.shared.application.JobNames;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * {@link ParquetExportPort}: reads PostgreSQL in one read-only REPEATABLE READ transaction (rows and data_as_of
 * from the same snapshot), loads an in-memory DuckDB table with fixed column types and writes it with
 * {@code COPY ... (FORMAT PARQUET)}. Columns are constants of this class; the scope is a bound parameter.
 */
public class DuckDbParquetExporter implements ParquetExportPort {

    private record Column(String name, String type, String source) {
        Column(String name, String type) {
            this(name, type, name);
        }
    }

    private record Spec(String table, String job, String scopeColumn, String orderBy, List<Column> columns) {
    }

    private static final List<Column> ROLLUP_COUNTS = List.of("total_vehicles", "operational_count",
                    "maintenance_count", "retired_count", "assigned_count", "unassigned_count", "unassigned_over_7d",
                    "added_1d", "removed_1d", "added_7d", "removed_7d", "total_drivers", "drivers_active",
                    "drivers_unassigned").stream().map(c -> new Column(c, "INTEGER")).toList();

    private static final Map<ExportDataset, Spec> SPECS = Map.of(
            ExportDataset.FLEET_DAILY_ROLLUP, new Spec("rpt.fleet_daily_rollup", JobNames.FLEET_DAILY_ROLLUP,
                    "scope_path", "scope_path", concat(List.of(new Column("snapshot_date", "DATE"),
                    new Column("scope_path", "VARCHAR")), ROLLUP_COUNTS, List.of(new Column("job_run_id", "VARCHAR")))),
            // driver_display (a person's name) is left out on purpose: no PII in files for the Data team.
            ExportDataset.VEHICLE_DAILY_SNAPSHOT, new Spec("rpt.vehicle_daily_snapshot", JobNames.FLEET_VEHICLE_SNAPSHOT,
                    "owning_tenant_path", "vehicle_id", List.of(new Column("snapshot_date", "DATE"),
                    new Column("vehicle_id", "BIGINT"), new Column("country_code", "VARCHAR"),
                    new Column("organization_id", "BIGINT"), new Column("owning_tenant_path", "VARCHAR"),
                    new Column("branch_path", "VARCHAR"), new Column("vin", "VARCHAR"),
                    new Column("license_plate", "VARCHAR"), new Column("model_code", "VARCHAR"),
                    new Column("org_display_name", "VARCHAR"), new Column("status", "VARCHAR"),
                    new Column("status_reason", "VARCHAR"), new Column("lock_state", "VARCHAR"),
                    new Column("has_active_driver", "BOOLEAN"), new Column("driver_id", "BIGINT"),
                    new Column("unassigned_days", "INTEGER"), new Column("is_new", "BOOLEAN"),
                    new Column("status_changed", "BOOLEAN"), new Column("sync_status", "VARCHAR"),
                    new Column("job_run_id", "VARCHAR"))));

    private static final int FETCH_SIZE = 1_000;
    private static final int BATCH_SIZE = 1_000;

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final TransactionTemplate snapshot;

    public DuckDbParquetExporter(JdbcTemplate jdbc, ObjectMapper json) {
        Objects.requireNonNull(jdbc, "jdbc must not be null");
        // Streams the rows (PostgreSQL only uses a cursor inside a transaction, which the export has).
        this.jdbc = new JdbcTemplate(Objects.requireNonNull(jdbc.getDataSource(), "jdbc needs a DataSource"));
        this.jdbc.setFetchSize(FETCH_SIZE);
        this.json = Objects.requireNonNull(json, "json must not be null");
        this.snapshot = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshot.setReadOnly(true);
    }

    @Override
    public ExportManifest export(ExportDataset dataset, LocalDate day, ScopePath scope, Path directory) {
        Spec spec = SPECS.get(dataset);
        Path dir = directory.toAbsolutePath();
        String base = dataset.id() + "_" + day + "_" + scope;
        Path parquet = dir.resolve(base + ".parquet");
        Path parquetTmp = dir.resolve(base + ".parquet.tmp");
        Path manifestTmp = dir.resolve(base + ".manifest.json.tmp");
        try {
            Files.createDirectories(dir);
            // Written under .tmp names, then moved: a failed run never leaves a half file under the final name,
            // and the manifest (moved last) only exists next to a complete Parquet file.
            ExportManifest written = snapshot.execute(tx -> write(spec, dataset, day, scope, parquetTmp));
            ExportManifest manifest = new ExportManifest(written.dataset(), day, written.scope(), written.rows(),
                    written.dataAsOf(), written.jobRunIds(), parquet.toString(), written.sha256());
            writeManifest(manifest, spec, manifestTmp);
            Files.move(parquetTmp, parquet, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            Files.move(manifestTmp, dir.resolve(base + ".manifest.json"),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return manifest;
        } catch (IOException e) {
            throw new UncheckedIOException("parquet export to " + dir + " failed", e);
        } finally {
            deleteQuietly(parquetTmp);
            deleteQuietly(manifestTmp);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // best effort: a leftover .tmp is never read as an export
        }
    }

    private ExportManifest write(Spec spec, ExportDataset dataset, LocalDate day, ScopePath scope, Path parquet) {
        Timestamp dataAsOf = jdbc.queryForObject("SELECT max(finished_at) FROM ops.job_run_log "
                + "WHERE job_name = ? AND target_date = ? AND status = 'SUCCESS'", Timestamp.class, spec.job(), day);
        if (dataAsOf == null) {
            throw new IllegalStateException(spec.job() + " has no successful build of " + day + ", nothing to export");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM ops.job_run_log WHERE job_name = ? "
                + "AND target_date = ? AND status = 'RUNNING')", Boolean.class, spec.job(), day))) {
            throw new IllegalStateException(spec.job() + " is rebuilding " + day + ", export it once the run ends");
        }
        String select = spec.columns().stream()
                .map(c -> "CAST(" + c.source() + " AS text) AS " + c.name()).collect(Collectors.joining(", "));
        String insert = spec.columns().stream()
                .map(c -> "CAST(? AS " + c.type() + ")").collect(Collectors.joining(", "));
        TreeSet<String> runIds = new TreeSet<>();
        long[] rows = {0};
        try (Connection duck = DriverManager.getConnection("jdbc:duckdb:"); Statement ddl = duck.createStatement()) {
            ddl.execute("CREATE TABLE export (" + spec.columns().stream()
                    .map(c -> c.name() + " " + c.type()).collect(Collectors.joining(", ")) + ")");
            try (PreparedStatement add = duck.prepareStatement("INSERT INTO export VALUES (" + insert + ")")) {
                jdbc.query("SELECT " + select + " FROM " + spec.table() + " WHERE snapshot_date = ? AND "
                        + spec.scopeColumn() + " <@ CAST(? AS ltree) ORDER BY " + spec.orderBy(), rs -> {
                    for (int i = 1; i <= spec.columns().size(); i++) {
                        add.setString(i, rs.getString(i));
                    }
                    add.addBatch();
                    String runId = rs.getString("job_run_id");
                    if (runId != null) {
                        runIds.add(runId);
                    }
                    if (++rows[0] % BATCH_SIZE == 0) {
                        add.executeBatch();
                    }
                }, day, scope.toString());
                add.executeBatch();
            }
            ddl.execute("COPY export TO '" + parquet.toString().replace("'", "''")
                    + "' (FORMAT PARQUET, COMPRESSION ZSTD)");
        } catch (SQLException e) {
            throw new IllegalStateException("parquet export of " + dataset.id() + " " + day + " failed", e);
        }
        return new ExportManifest(dataset, day, scope.toString(), rows[0], dataAsOf.toInstant(),
                List.copyOf(runIds), parquet.toString(), sha256(parquet));
    }

    private void writeManifest(ExportManifest m, Spec spec, Path file) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dataset", m.dataset().id());
        body.put("snapshot_date", m.snapshotDate().toString());
        body.put("scope", m.scope());
        body.put("rows", m.rows());
        body.put("data_as_of", m.dataAsOf().toString());
        body.put("job_run_ids", m.jobRunIds());
        body.put("columns", spec.columns().stream().map(c -> Map.of("name", c.name(), "type", c.type())).toList());
        body.put("file", Path.of(m.parquetFile()).getFileName().toString());
        body.put("sha256", m.sha256());
        try {
            json.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), body);
        } catch (IOException e) {
            throw new UncheckedIOException("manifest " + file + " not written", e);
        }
    }

    private static String sha256(Path file) {
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
            in.transferTo(java.io.OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @SafeVarargs
    private static List<Column> concat(List<Column>... parts) {
        List<Column> all = new ArrayList<>();
        for (List<Column> part : parts) {
            all.addAll(part);
        }
        return List.copyOf(all);
    }
}
