package com.company.report.unit;

import com.company.report.access.domain.ScopeAccess;
import com.company.report.access.domain.ScopeAccessDeniedException;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.access.domain.ScopeGrant;
import com.company.report.access.domain.ScopeMode;
import com.company.report.shared.ScopePath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScopeAccessTest {

    private static final ScopePath VN = ScopePath.parse("vn");
    private static final ScopePath XANH = ScopePath.parse("vn.xanh_ha_noi");
    private static final ScopePath CAU_GIAY = ScopePath.parse("vn.xanh_ha_noi.cau_giay");
    private static final ScopePath GSM = ScopePath.parse("vn.gsm_sai_gon");

    @Test
    @DisplayName("SELF_AND_CHILDREN: own node and below, rows <@ the requested node")
    void selfAndChildren() {
        List<ScopeGrant> grants = List.of(new ScopeGrant(XANH, ScopeMode.SELF_AND_CHILDREN));

        assertEquals(new ScopeFilter(XANH, true), ScopeAccess.resolve(grants, XANH));
        assertEquals(new ScopeFilter(CAU_GIAY, true), ScopeAccess.resolve(grants, CAU_GIAY), "narrowing is allowed");
        assertThrows(ScopeAccessDeniedException.class, () -> ScopeAccess.resolve(grants, VN), "the parent widens");
        assertThrows(ScopeAccessDeniedException.class, () -> ScopeAccess.resolve(grants, GSM), "a sibling region");
    }

    @Test
    @DisplayName("SELF_ONLY: exactly the node, children excluded from the rows")
    void selfOnly() {
        List<ScopeGrant> grants = List.of(new ScopeGrant(XANH, ScopeMode.SELF_ONLY));

        ScopeFilter filter = ScopeAccess.resolve(grants, XANH);
        assertEquals(new ScopeFilter(XANH, false), filter);
        assertFalse(filter.covers(CAU_GIAY), "a child row is not visible");
        assertThrows(ScopeAccessDeniedException.class, () -> ScopeAccess.resolve(grants, CAU_GIAY));
    }

    @Test
    @DisplayName("GLOBAL: any requested scope, rows <@ it")
    void global() {
        List<ScopeGrant> grants = List.of(new ScopeGrant(VN, ScopeMode.GLOBAL));

        assertEquals(new ScopeFilter(GSM, true), ScopeAccess.resolve(grants, GSM));
        assertEquals(new ScopeFilter(VN, true), ScopeAccess.resolve(grants, VN));
    }

    @Test
    @DisplayName("label boundary: a grant on vn.ha_noi does not reach vn.ha_noi_2 (no string prefix)")
    void labelBoundary() {
        List<ScopeGrant> grants = List.of(new ScopeGrant(ScopePath.parse("vn.ha_noi"), ScopeMode.SELF_AND_CHILDREN));

        assertThrows(ScopeAccessDeniedException.class, () -> ScopeAccess.resolve(grants, ScopePath.parse("vn.ha_noi_2")));
        assertFalse(new ScopeFilter(ScopePath.parse("vn.ha_noi"), true).covers(ScopePath.parse("vn.ha_noi_2")));
    }

    @Test
    @DisplayName("SELF_ONLY and SELF_AND_CHILDREN on the same node: the widest grant wins")
    void widestGrantWins() {
        List<ScopeGrant> grants = List.of(new ScopeGrant(XANH, ScopeMode.SELF_ONLY),
                new ScopeGrant(XANH, ScopeMode.SELF_AND_CHILDREN));

        assertTrue(ScopeAccess.resolve(grants, XANH).includeDescendants());
    }

    @Test
    @DisplayName("no grant at all: denied, and the message names only the requested scope")
    void noGrant() {
        ScopeAccessDeniedException e = assertThrows(ScopeAccessDeniedException.class,
                () -> ScopeAccess.resolve(List.of(), XANH));

        assertEquals("no access to scope vn.xanh_ha_noi", e.getMessage());
    }
}
