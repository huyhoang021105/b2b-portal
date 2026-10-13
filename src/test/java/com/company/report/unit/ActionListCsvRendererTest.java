package com.company.report.unit;

import com.company.report.errorcase.adapter.out.ActionListCsvRenderer;
import com.company.report.errorcase.domain.*;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ActionListCsvRendererTest {
    private static ErrorCase row(String note) {
        var at = Instant.parse("2026-10-13T00:00:00Z");
        return new ErrorCase("id","fp","TEST","component","CODE",ErrorSeverity.P1,ErrorCaseStatus.NEW,3,at,at,"vn",null,note,null,null,null);
    }
    @Test void emptyHeaderAndRowLimit() {
        var empty = new String(ActionListCsvRenderer.render(List.of()),StandardCharsets.UTF_8);
        assertEquals(16,empty.trim().split(",").length); assertTrue(empty.endsWith("\r\n"));
        assertThrows(IllegalArgumentException.class,() -> ActionListCsvRenderer.render(Collections.nCopies(10_001,row("note"))));
    }
    @Test void quotesNewlinesUnicodeAndFormulaVectors() throws Exception {
        var notes = Arrays.asList(null,"chốt, \"x\"\r\nbước 2","=1+1","+1","-1","@SUM(1)","  =1","\t=1","\rtext","\ntext","\u00a0=1","\ufeff=1","＝1","＋1","－1","＠SUM(1)","x\",=1");
        byte[] bytes = ActionListCsvRenderer.render(notes.stream().map(ActionListCsvRendererTest::row).toList());
        var csv = new String(bytes,StandardCharsets.UTF_8);
        assertTrue(csv.contains("\"chốt, \"\"x\"\"\r\nbước 2\"")); assertTrue(csv.contains("\"\t=1+1\""));
        var dir = Path.of("build/w5-artifacts/csv"); Files.createDirectories(dir); Files.write(dir.resolve("action-list.csv"),bytes);
    }

    @Test void byteCapUsesEncodedUtf8LengthAndAllowsExactBoundary() {
        var rows = List.of(row("Tiếng Việt 😀"));
        var bytes = ActionListCsvRenderer.render(rows);
        assertArrayEquals(bytes, ActionListCsvRenderer.render(rows, bytes.length));
        assertThrows(IllegalArgumentException.class, () -> ActionListCsvRenderer.render(rows, bytes.length - 1));
        assertThrows(IllegalArgumentException.class, () -> ActionListCsvRenderer.render(List.of(), 1));
    }
}
