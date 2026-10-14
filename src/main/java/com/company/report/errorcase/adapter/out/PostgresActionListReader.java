package com.company.report.errorcase.adapter.out;

import com.company.report.shared.adapter.out.PostgresDatasetVersionReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.errorcase.application.ActionListReadResult;
import com.company.report.errorcase.application.port.ActionListReadPort;
import com.company.report.errorcase.application.usecase.ActionListService;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import com.company.report.shared.adapter.out.ReportQueryTimeout;
import com.company.report.shared.application.OperationsUnavailableException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;

public class PostgresActionListReader implements ActionListReadPort {
    private final JdbcTemplate jdbc;
    private final ReportAccessService access;
    private final ActionListService queries;
    private final ActionListCursorCodec cursors;
    private final TransactionTemplate tx;
    public PostgresActionListReader(JdbcTemplate jdbc, ReportAccessService access,
            ActionListService queries, ActionListCursorCodec cursors) {
        this.jdbc = jdbc;
        this.access = access;
        this.queries = queries;
        this.cursors = cursors;
        tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.setReadOnly(true);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setTimeout(15);
    }
    @Override public ActionListReadResult read(long caller, ScopePath scope, ActionListFilters filters, String cursor, int size) {
        if (size < 1 || size > 200) throw new IllegalArgumentException("page_size must be 1..200");
        try {
            return ReportQueryTimeout.run(() -> tx.execute(ignored -> {
                jdbc.execute("SET LOCAL statement_timeout = '5s'");
                Instant started = jdbc.queryForObject("SELECT transaction_timestamp()", (rs,i) -> rs.getTimestamp(1).toInstant());
                var resolved = access.filterFor(caller, scope);
                var query = new ActionListQuery(resolved, filters.statuses(), filters.severity(), filters.assignee(), filters.component(), filters.sort());
                var version = new PostgresDatasetVersionReader(jdbc)
                        .current(ActionListDataset.NAME, ActionListDataset.PARTITION, ActionListDataset.PARTITION);
                var page = queries.page(query, cursor == null ? null : cursors.decode(cursor, query, version.revision()), size);
                return new ActionListReadResult(page.items(), page.next() == null ? null : cursors.encode(page.next(), query, version.revision()), started, version);
            }));
        } catch (DataAccessResourceFailureException | TransactionException ex) {
            throw new OperationsUnavailableException("action list database unavailable, retry later");
        }
    }
}
