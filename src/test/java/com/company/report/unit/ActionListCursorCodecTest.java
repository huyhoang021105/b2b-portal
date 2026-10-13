package com.company.report.unit;

import com.company.report.access.domain.ScopeFilter;
import com.company.report.errorcase.adapter.out.ActionListCursorCodec;
import com.company.report.errorcase.domain.*;
import com.company.report.shared.ScopePath;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.*;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class ActionListCursorCodecTest {
    private final ActionListCursorCodec codec = new ActionListCursorCodec(new ObjectMapper().findAndRegisterModules());
    private ActionListQuery query(ActionListSort sort, Set<ErrorCaseStatus> statuses, String assignee, String component) {
        return new ActionListQuery(new ScopeFilter(ScopePath.parse("vn.team"), true), statuses, null, assignee, component, sort);
    }
    @Test void allSortsRoundTripStringIdsAndMicrosecondsIncludingNullDueAt() {
        for (var sort : ActionListSort.values()) {
            var query = query(sort,null,null,null);
            var position = new ActionListPosition(sort,sort==ActionListSort.CASE_ID?null:Instant.parse("2026-10-12T12:00:00.123456Z"),"case-|\"đ");
            assertEquals(position,codec.decode(codec.encode(position,query),query));
        }
        var query = query(ActionListSort.DUE_AT,null,null,null);
        var position = new ActionListPosition(ActionListSort.DUE_AT,null,"case-null");
        assertEquals(position,codec.decode(codec.encode(position,query),query));
    }
    @Test void contextEncodingDistinguishesDelimitersLiteralNullAndCanonicalStatusSets() {
        var a=query(ActionListSort.CASE_ID,Set.of(ErrorCaseStatus.NEW,ErrorCaseStatus.REOPENED),"a|b","c");
        var p=new ActionListPosition(ActionListSort.CASE_ID,null,"case-a"); String token=codec.encode(p,a);
        assertEquals(p,codec.decode(token,query(ActionListSort.CASE_ID,new LinkedHashSet<>(List.of(ErrorCaseStatus.REOPENED,ErrorCaseStatus.NEW)),"a|b","c")));
        assertThrows(IllegalArgumentException.class,()->codec.decode(token,query(ActionListSort.CASE_ID,a.statuses(),"a","b|c")));
        var absent=query(ActionListSort.CASE_ID,null,null,null);
        assertThrows(IllegalArgumentException.class,()->codec.decode(codec.encode(p,absent),query(ActionListSort.CASE_ID,null,"null",null)));
    }
    @Test void malformedUnknownFieldsDuplicateKeysInvalidPrecisionAndIdAreRejected() throws Exception {
        var query=query(ActionListSort.LAST_SEEN_DESC,null,null,null);
        var good=new String(Base64.getUrlDecoder().decode(codec.encode(new ActionListPosition(query.sort(),Instant.parse("2026-10-12T12:00:00.123456Z"),"case-a"),query)),StandardCharsets.UTF_8);
        for (String raw : List.of("null",good+" {}",good.replace("\"schemaVersion\":1","\"schemaVersion\":2"),
                good.replace("\"schemaVersion\":1","\"schemaVersion\":1.5"),good.replace("\"schemaVersion\":1","\"schemaVersion\":null"),
                good.replace(".123456Z",".123456789Z"),good.replace("case-a",""),
                good.substring(0,good.length()-1)+",\"extra\":true}",good.substring(0,good.length()-1)+",\"caseId\":\"case-b\"}")) {
            String token=Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
            assertThrows(IllegalArgumentException.class,()->codec.decode(token,query),raw);
        }
        for (String token:List.of("", "bad", "x".repeat(2049))) assertThrows(IllegalArgumentException.class,()->codec.decode(token,query));
    }
}
