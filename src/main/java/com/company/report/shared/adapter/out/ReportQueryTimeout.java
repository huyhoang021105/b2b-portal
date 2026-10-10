package com.company.report.shared.adapter.out;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.sql.SQLException;
import java.util.Objects;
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

    /** A template on the same DataSource whose statements are cancelled after {@code timeoutSeconds}. */
    public static NamedParameterJdbcTemplate jdbc(JdbcTemplate source, int timeoutSeconds) {
        JdbcTemplate withTimeout = new JdbcTemplate(Objects.requireNonNull(source.getDataSource()));
        withTimeout.setQueryTimeout(timeoutSeconds);
        return new NamedParameterJdbcTemplate(withTimeout);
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
