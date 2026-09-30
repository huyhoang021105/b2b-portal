package com.company.report.unit;

import com.company.report.shared.application.JobFailureMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobFailureMessageTest {

    @Test
    @DisplayName("keeps the root cause and drops the Postgres Detail line with row values")
    void keepsFirstLineOfRootCause() {
        RuntimeException root = new RuntimeException(
                "ERROR: duplicate key value violates unique constraint \"pk\"\n  Detail: Key (id)=(42) already exists.");
        IllegalStateException wrapper = new IllegalStateException("PreparedStatementCallback; SQL [INSERT ...]", root);

        String message = JobFailureMessage.of(wrapper);

        assertEquals("RuntimeException: ERROR: duplicate key value violates unique constraint \"pk\"", message);
        assertFalse(message.contains("42"));
    }

    @Test
    @DisplayName("caps the text at 200 characters")
    void capsLength() {
        String message = JobFailureMessage.of(new IllegalArgumentException("x".repeat(1_000)));

        assertEquals(JobFailureMessage.MAX_LENGTH, message.length());
    }

    @Test
    @DisplayName("uses the class name alone when the exception has no message")
    void classNameWhenNoMessage() {
        assertEquals("NullPointerException", JobFailureMessage.of(new NullPointerException()));
    }

    @Test
    @DisplayName("terminates on a cause chain that loops back on itself")
    void cyclicCauseChainTerminates() {
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b", a);
        a.initCause(b);

        String message = JobFailureMessage.of(a);

        assertTrue(message.startsWith("RuntimeException: "));
    }
}
