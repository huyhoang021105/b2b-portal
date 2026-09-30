package com.company.report.shared.application;

/**
 * Turns a job failure into the short text stored in {@code ops.job_run_log.error_message}.
 * <p>
 * Keeps only the root cause's class name and the first line of its message, capped at
 * {@link #MAX_LENGTH} characters. Postgres puts row values on the following "Detail:" line and
 * Spring prefixes the SQL text, so neither reaches the log, and no event payload is written
 * (decision 008).
 */
public final class JobFailureMessage {

    public static final int MAX_LENGTH = 200;

    // A cause chain can loop (a -> b -> a); stop after this many hops instead of spinning.
    private static final int MAX_CAUSE_DEPTH = 20;

    private JobFailureMessage() {
    }

    public static String of(Throwable failure) {
        Throwable root = rootCause(failure);
        String name = root.getClass().getSimpleName();
        String message = root.getMessage();
        String text = (message == null || message.isBlank())
                ? name
                : name + ": " + firstLine(message);
        return text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH);
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable current = failure;
        for (int hops = 0; hops < MAX_CAUSE_DEPTH && current.getCause() != null; hops++) {
            current = current.getCause();
        }
        return current;
    }

    private static String firstLine(String message) {
        String trimmed = message.strip();
        int end = trimmed.indexOf('\n');
        return (end < 0 ? trimmed : trimmed.substring(0, end)).strip();
    }
}
