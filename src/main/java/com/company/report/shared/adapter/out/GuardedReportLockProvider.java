package com.company.report.shared.adapter.out;

import net.javacrumbs.shedlock.core.*;
import javax.sql.DataSource;
import java.sql.*;
import java.util.Optional;

/** A live DB session also excludes writers if a ShedLock lease expires before an owner exits. */
public final class GuardedReportLockProvider implements LockProvider {
    private final LockProvider leases;
    private final DataSource dataSource;
    public GuardedReportLockProvider(LockProvider leases, DataSource dataSource) {
        this.leases = leases; this.dataSource = dataSource;
    }
    @Override public Optional<SimpleLock> lock(LockConfiguration configuration) {
        Connection guard = null;
        try {
            guard = dataSource.getConnection();
            try (var statement = guard.createStatement(); var result = statement.executeQuery("SELECT pg_try_advisory_lock(7420,1)")) {
                result.next();
                if (!result.getBoolean(1)) { guard.close(); return Optional.empty(); }
            }
            var lease = leases.lock(configuration);
            if (lease.isEmpty()) { release(guard); return Optional.empty(); }
            Connection owned = guard;
            return Optional.of(() -> { try { lease.get().unlock(); } finally { release(owned); } });
        } catch (RuntimeException | SQLException ex) {
            if (guard != null) release(guard);
            throw new IllegalStateException("Unable to acquire report write guard",ex);
        }
    }
    private static void release(Connection connection) {
        try {
            try (var statement = connection.createStatement()) { statement.execute("SELECT pg_advisory_unlock(7420,1)"); }
        } catch (SQLException ex) {
            // Evict a connection whose session lock cannot be released instead of returning it to a pool.
            try { connection.abort(Runnable::run); } catch (SQLException ignored) { }
        } finally { try { connection.close(); } catch (SQLException ignored) { } }
    }
}
