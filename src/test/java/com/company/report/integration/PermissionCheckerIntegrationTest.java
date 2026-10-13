package com.company.report.integration;

import com.company.report.access.adapter.out.PostgresPermissionGrantReader;
import com.company.report.access.application.usecase.PermissionChecker;
import com.company.report.access.domain.PermissionDeniedException;
import com.company.report.shared.ScopePath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Write permission read from authz.user_permission_grant on the seeded users (V15):
 * 7005 ALLOW on xanh_ha_noi, 7018 ALLOW on vn with DENY on xanh_ha_noi, 7036 a revoked ALLOW, 7002 another code only,
 * 7001 an ALLOW recorded under another country.
 */
@Testcontainers
class PermissionCheckerIntegrationTest {

    private static final String WRITE = PermissionChecker.ERROR_CASE_WRITE;
    private static final ScopePath CAU_GIAY = ScopePath.parse("vn.xanh_ha_noi.cau_giay");
    private static final ScopePath QUAN_1 = ScopePath.parse("vn.gsm_sai_gon.quan_1");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("b2b_portal").withUsername("b2b_portal").withPassword("postgres")
            .withNetworkMode(System.getenv().getOrDefault("W4_TEST_NETWORK", "bridge"));

    private static JdbcTemplate jdbc;
    private static PermissionChecker checker;

    @BeforeAll
    static void seedGrants() {
        jdbc = MockFleetEvents.migrate(POSTGRES);
        jdbc.update("""
                INSERT INTO authz.permission(permission_code, namespace, resource, action, description, name)
                VALUES (?, 'report', 'error-case', 'write', 'PATCH Action List case', 'Error case write'),
                       ('report:error-case:read', 'report', 'error-case', 'read', 'read only', 'Error case read')
                """, WRITE);
        grant(1, 7005, WRITE, "ALLOW", "vn.xanh_ha_noi", false);
        grant(2, 7018, WRITE, "ALLOW", "vn", false);
        grant(3, 7018, WRITE, "DENY", "vn.xanh_ha_noi", false);
        grant(4, 7036, WRITE, "ALLOW", "vn", true);
        grant(5, 7002, "report:error-case:read", "ALLOW", "vn", false);
        grant(7, 7001, WRITE, "ALLOW", "vn", false, "sg");
        checker = new PermissionChecker(new PostgresPermissionGrantReader(jdbc));
    }

    private static void grant(long id, long user, String code, String effect, String scope, boolean revoked) {
        grant(id, user, code, effect, scope, revoked, "vn");
    }

    private static void grant(long id, long user, String code, String effect, String scope, boolean revoked,
                              String country) {
        jdbc.update("""
                INSERT INTO authz.user_permission_grant(id, country_code, user_account_id, permission_code, effect,
                    scope_tenant_path, granted_by, active, revoked_at)
                VALUES (?, ?, ?, ?, ?, ?::ltree, 7036, ?, ?)
                """, id, country, user, code, effect, scope, !revoked,
                revoked ? Timestamp.valueOf("2026-10-01 00:00:00") : null);
    }

    @Test
    @DisplayName("ALLOW on the region: a branch case is writable, another region's case is 403")
    void allowOnRegion() {
        assertDoesNotThrow(() -> checker.require(7005, WRITE, CAU_GIAY));
        assertThrows(PermissionDeniedException.class, () -> checker.require(7005, WRITE, QUAN_1));
    }

    @Test
    @DisplayName("DENY wins: ALLOW on vn but DENY on xanh_ha_noi refuses cau_giay, still allows quan_1")
    void denyWins() {
        assertThrows(PermissionDeniedException.class, () -> checker.require(7018, WRITE, CAU_GIAY));
        assertDoesNotThrow(() -> checker.require(7018, WRITE, QUAN_1));
    }

    @Test
    @DisplayName("a revoked grant gives nothing; a read permission is not a write permission")
    void revokedAndReadOnly() {
        assertThrows(PermissionDeniedException.class, () -> checker.require(7036, WRITE, QUAN_1));
        assertThrows(PermissionDeniedException.class, () -> checker.require(7002, WRITE, QUAN_1));
    }

    @Test
    @DisplayName("a grant recorded under another country never counts for a vn case")
    void otherCountryIgnored() {
        assertThrows(PermissionDeniedException.class, () -> checker.require(7001, WRITE, QUAN_1));
    }

    @Test
    @DisplayName("runs on the writer's connection: a revoke not yet committed in the same transaction is seen")
    void readsOnTheWriterConnection() {
        grant(6, 7004, WRITE, "ALLOW", "vn", false);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(Objects.requireNonNull(jdbc.getDataSource())));

        tx.executeWithoutResult(status -> {
            assertDoesNotThrow(() -> checker.require(7004, WRITE, QUAN_1));
            jdbc.update("UPDATE authz.user_permission_grant SET active = false, revoked_at = now() WHERE id = 6");
            assertThrows(PermissionDeniedException.class, () -> checker.require(7004, WRITE, QUAN_1));
            status.setRollbackOnly();
        });
        assertDoesNotThrow(() -> checker.require(7004, WRITE, QUAN_1), "rolled back: the grant is still in force");
    }
}
