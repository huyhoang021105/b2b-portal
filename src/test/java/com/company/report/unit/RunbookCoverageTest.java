package com.company.report.unit;

import com.company.report.alerting.domain.AlertRule;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * "Alert without a runbook" caps the grade at level 3 (03-cach-cham-diem): every rule must point to a runbook
 * that exists, says when it fires, how to check and how to fix, and is listed in the index. Adding a rule
 * without its runbook fails the build.
 */
class RunbookCoverageTest {

    @ParameterizedTest(name = "{0}")
    @EnumSource(AlertRule.class)
    void everyRuleHasACompleteRunbook(AlertRule rule) throws Exception {
        Path runbook = Path.of(rule.runbook());
        assertTrue(Files.isRegularFile(runbook), "missing " + runbook);

        String text = Files.readString(runbook);
        for (String section : new String[]{"**Bắn khi:**", "## Kiểm tra", "## Xử lý", "**Đóng khi:**"}) {
            assertTrue(text.contains(section), runbook + " has no section " + section);
        }
        assertTrue(Files.readString(Path.of("docs/runbooks/README.md")).contains("(" + rule.name() + ".md)"),
                rule + " is not listed in docs/runbooks/README.md");
    }
}
