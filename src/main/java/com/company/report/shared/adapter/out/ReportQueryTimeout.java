package com.company.report.shared.adapter.out;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;

import java.sql.SQLException;
import java.util.function.Supplier;

/**
 * Report queries run with a JDBC timeout. PostgreSQL cancels them with SQLState 57014 and Spring translates that
 * to DataAccessResourceFailureException (class 57), the same type as a lost connection; this tells the two apart
 * so a timeout becomes QueryTimeoutException (HTTP 503) and anything else stays an error.
 */
public final class ReportQueryTimeout {

    private static final String QUERY_CANCELED = "57014";

    private ReportQueryTimeout() {
    }

    public static <T> T run(Supplier<T> query) {
        try {
            return query.get();
        } catch (DataAccessResourceFailureException ex) {
            if (ex.getMostSpecificCause() instanceof SQLException sql && QUERY_CANCELED.equals(sql.getSQLState())) {
                throw new QueryTimeoutException("report query timed out", ex);
            }
            throw ex;
        }
    }
}
