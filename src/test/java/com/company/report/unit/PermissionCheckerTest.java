package com.company.report.unit;

import com.company.report.access.adapter.in.AccessExceptionHandler;
import com.company.report.access.application.port.PermissionGrantReader;
import com.company.report.access.application.usecase.PermissionChecker;
import com.company.report.access.domain.PermissionDeniedException;
import com.company.report.access.domain.PermissionGrant;
import com.company.report.shared.ScopePath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PermissionCheckerTest {

    private static final ScopePath XANH = ScopePath.parse("vn.xanh_ha_noi");
    private static final ScopePath CAU_GIAY = ScopePath.parse("vn.xanh_ha_noi.cau_giay");
    private static final String WRITE = PermissionChecker.ERROR_CASE_WRITE;

    private final PermissionGrantReader grants = mock(PermissionGrantReader.class);
    private final PermissionChecker checker = new PermissionChecker(grants);

    @Test
    @DisplayName("an ALLOW on a node covers the node and its subtree, label by label")
    void allowCoversSubtree() {
        List<PermissionGrant> allow = List.of(PermissionGrant.allow(XANH));

        assertTrue(PermissionGrant.permits(allow, XANH));
        assertTrue(PermissionGrant.permits(allow, CAU_GIAY));
        assertFalse(PermissionGrant.permits(allow, ScopePath.parse("vn")));
        assertFalse(PermissionGrant.permits(allow, ScopePath.parse("vn.xanh_ha_noi_2")));
    }

    @Test
    @DisplayName("a DENY above or on the case scope wins over any ALLOW")
    void denyWins() {
        List<PermissionGrant> mixed = List.of(PermissionGrant.allow(ScopePath.parse("vn")), PermissionGrant.deny(XANH));

        assertFalse(PermissionGrant.permits(mixed, CAU_GIAY));
        assertTrue(PermissionGrant.permits(mixed, ScopePath.parse("vn.gsm_sai_gon")));
    }

    @Test
    @DisplayName("nested grants: an ALLOW below a DENY stays denied; a DENY below an ALLOW cuts only its subtree")
    void nestedGrants() {
        List<PermissionGrant> allowUnderDeny = List.of(PermissionGrant.deny(XANH), PermissionGrant.allow(CAU_GIAY));
        List<PermissionGrant> denyUnderAllow = List.of(PermissionGrant.allow(XANH), PermissionGrant.deny(CAU_GIAY));

        assertFalse(PermissionGrant.permits(allowUnderDeny, CAU_GIAY));
        assertTrue(PermissionGrant.permits(denyUnderAllow, ScopePath.parse("vn.xanh_ha_noi.long_bien")));
        assertFalse(PermissionGrant.permits(denyUnderAllow, ScopePath.parse("vn.xanh_ha_noi.cau_giay.kho_1")));
        assertTrue(PermissionGrant.permits(denyUnderAllow, XANH));
    }

    @Test
    @DisplayName("no grant, or a case without tenant, is never writable")
    void nothingIsDenied() {
        assertFalse(PermissionGrant.permits(List.of(), XANH));
        assertFalse(PermissionGrant.permits(List.of(PermissionGrant.allow(ScopePath.parse("vn"))), null));
    }

    @Test
    @DisplayName("require reads the caller's grants in the case's country (the root label) and passes when covered")
    void requirePasses() {
        when(grants.activeGrants(7005, WRITE, "vn")).thenReturn(List.of(PermissionGrant.allow(XANH)));

        assertDoesNotThrow(() -> checker.require(7005, WRITE, CAU_GIAY));
        verify(grants).activeGrants(7005, WRITE, "vn");
    }

    @Test
    @DisplayName("require refuses with a message naming neither the case's tenant nor the permission")
    void requireRefuses() {
        when(grants.activeGrants(7005, WRITE, "vn")).thenReturn(List.of(PermissionGrant.allow(CAU_GIAY)));

        PermissionDeniedException denied = assertThrows(PermissionDeniedException.class,
                () -> checker.require(7005, WRITE, XANH));
        assertEquals("missing write permission", denied.getMessage());
    }

    @Test
    @DisplayName("a case without tenant is refused before any grant is read")
    void nullScopeIsRefused() {
        assertThrows(PermissionDeniedException.class, () -> checker.require(7005, WRITE, null));
        verifyNoInteractions(grants);
    }

    @Test
    @DisplayName("a missing permission is answered 403 in the shared error envelope, without the tenant")
    void deniedIsForbidden() {
        var response = new AccessExceptionHandler().missingPermission(new PermissionDeniedException());

        assertEquals(403, response.getStatusCode().value());
        assertEquals("missing write permission", response.getBody().message());
    }

    @Test
    @DisplayName("a malformed permission code is a programming error, not a 403")
    void rejectsBadCode() {
        assertThrows(IllegalArgumentException.class, () -> checker.require(7005, "ERROR_CASE_WRITE", XANH));
        verify(grants, org.mockito.Mockito.never()).activeGrants(anyLong(), anyString(), anyString());
    }
}
