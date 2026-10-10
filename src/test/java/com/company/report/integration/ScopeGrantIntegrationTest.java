package com.company.report.integration;

import com.company.report.access.adapter.out.PostgresScopeGrantReader;
import com.company.report.access.application.usecase.ReportAccessService;
import com.company.report.access.domain.ScopeAccessDeniedException;
import com.company.report.access.domain.ScopeFilter;
import com.company.report.access.domain.ScopeGrant;
import com.company.report.access.domain.ScopeMode;
import com.company.report.shared.ScopePath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Scope grants read from the seeded authz.user_role_assignment (V15) at 08/10/2026, one user per case:
 * 7005 SELF_AND_CHILDREN cau_giay, 7002 SELF_ONLY quan_1, 7036 GLOBAL vn, 7004 both modes on xanh_ha_noi,
 * 7001 only grant expired on 11/09, 7018 one grant revoked and one still active.
 */
@Testcontainers
class ScopeGrantIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");
    private static final ScopePath VN = ScopePath.parse("vn");
    private static final ScopePath XANH = ScopePath.parse("vn.xanh_ha_noi");
    private static final ScopePath CAU_GIAY = ScopePath.parse("vn.xanh_ha_noi.cau_giay");
    private static final ScopePath LONG_BIEN = ScopePath.parse("vn.xanh_ha_noi.long_bien");
    private static final ScopePath QUAN_1 = ScopePath.parse("vn.gsm_sai_gon.quan_1");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static PostgresScopeGrantReader reader;
    private static ReportAccessService access;

    @BeforeAll
    static void migrate() {
        reader = new PostgresScopeGrantReader(MockFleetEvents.migrate(POSTGRES));
        access = new ReportAccessService(reader, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("SELF_AND_CHILDREN (7005): own branch with children rows; the parent region is refused")
    void selfAndChildren() {
        assertEquals(new ScopeFilter(CAU_GIAY, true), access.filterFor(7005, CAU_GIAY));
        assertThrows(ScopeAccessDeniedException.class, () -> access.filterFor(7005, XANH));
    }

    @Test
    @DisplayName("SELF_ONLY (7002): exactly quan_1, its region is refused")
    void selfOnly() {
        assertEquals(new ScopeFilter(QUAN_1, false), access.filterFor(7002, QUAN_1));
        assertThrows(ScopeAccessDeniedException.class, () -> access.filterFor(7002, ScopePath.parse("vn.gsm_sai_gon")));
    }

    @Test
    @DisplayName("GLOBAL (7036): the whole country, or any scope it names")
    void global() {
        assertEquals(new ScopeFilter(VN, true), access.filterFor(7036, VN));
        assertEquals(new ScopeFilter(QUAN_1, true), access.filterFor(7036, QUAN_1));
    }

    @Test
    @DisplayName("both modes on the same node (7004): the wider SELF_AND_CHILDREN applies")
    void bothModes() {
        assertEquals(new ScopeFilter(XANH, true), access.filterFor(7004, XANH));
    }

    @Test
    @DisplayName("an expired grant (7001, until 11/09) gives nothing on 08/10, but did on 01/09")
    void expiredGrant() {
        assertThrows(ScopeAccessDeniedException.class, () -> access.filterFor(7001, XANH));
        assertEquals(List.of(new ScopeGrant(XANH, ScopeMode.SELF_AND_CHILDREN)),
                reader.activeGrants(7001, Instant.parse("2026-09-01T00:00:00Z")));
    }

    @Test
    @DisplayName("a revoked grant (7018 SELF_ONLY) is ignored, the active one is kept")
    void revokedGrant() {
        assertEquals(List.of(new ScopeGrant(LONG_BIEN, ScopeMode.SELF_AND_CHILDREN)), reader.activeGrants(7018, NOW));
    }
}
