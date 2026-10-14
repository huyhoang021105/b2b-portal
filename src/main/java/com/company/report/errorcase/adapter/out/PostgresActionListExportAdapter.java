package com.company.report.errorcase.adapter.out;

import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.errorcase.application.port.ActionListExportPort;
import com.company.report.errorcase.application.port.ActionListQueryPort;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Objects;
import com.company.report.shared.application.OperationsUnavailableException;

/** Access reader and query port must use the same DataSource as this read transaction. */
public class PostgresActionListExportAdapter implements ActionListExportPort {
    private final JdbcTemplate jdbc;
    private final ReportAccessService access;
    private final ActionListQueryPort queries;
    private final ActionListExportLimits limits;
    private final TransactionTemplate transaction;

    public PostgresActionListExportAdapter(JdbcTemplate jdbc, ReportAccessService access,
                                          ActionListQueryPort queries, ActionListExportLimits limits) {
        this.jdbc = Objects.requireNonNull(jdbc);
        this.access = Objects.requireNonNull(access);
        this.queries = Objects.requireNonNull(queries);
        this.limits = Objects.requireNonNull(limits);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        transaction.setReadOnly(true);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        transaction.setTimeout((int) ((limits.timeout().toMillis() + 999) / 1000));
    }

    @Override public ActionListExport read(long caller, ScopePath requestedScope, ActionListFilters filters) {
        try {
            return Objects.requireNonNull(transaction.execute(status -> ReportQueryTimeout.run(() -> {
                long started = System.nanoTime();
                statementBudget(started);
                // Grants are read inside the same snapshot as every page; no cache bypasses this check.
                var scope = access.filterFor(caller, requestedScope);
                var query = new ActionListQuery(scope, filters.statuses(), filters.severity(),
                        filters.assignee(), filters.component(), filters.sort());
                var readAt = Objects.requireNonNull(jdbc.queryForObject("SELECT transaction_timestamp()", Timestamp.class)).toInstant();
                var version = new PostgresDatasetVersionReader(jdbc)
                        .current(ActionListDataset.NAME, ActionListDataset.PARTITION, ActionListDataset.PARTITION);
                var rows = new ArrayList<ErrorCase>();
                ActionListPosition after = null;
                while (true) {
                    statementBudget(started);
                    int fetch = Math.min(200, limits.maxRows() - rows.size() + 1);
                    var page = queries.page(query, after, fetch);
                    if (page.size() > limits.maxRows() - rows.size())
                        throw new IllegalArgumentException("CSV row limit exceeded; narrow the filters");
                    rows.addAll(page);
                    if (page.size() < fetch) break;
                    after = query.sort().position(page.get(page.size() - 1));
                }
                statementBudget(started);
                return new ActionListExport(rows, query, readAt, version.revision(), version.committedAt());
            })));
        } catch (TransactionTimedOutException ex) {
            throw new QueryTimeoutException("CSV export timed out", ex);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException ex) {
            throw new OperationsUnavailableException("CSV export database unavailable");
        }
    }

    private void statementBudget(long started) {
        long remaining = limits.timeout().toNanos() - (System.nanoTime() - started);
        if (remaining <= 0) throw new QueryTimeoutException("CSV export timed out");
        long millis = Math.min(limits.queryTimeout().toMillis(), Math.max(1, remaining / 1_000_000));
        jdbc.execute("SET LOCAL statement_timeout = " + millis);
    }
}
