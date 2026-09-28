package com.company.report.arch;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * Enforces the dependency rule from chung/02: arrows point from the shell
 * (adapter, bootstrap) into the core (domain, application), never back out.
 * The core is plain Java — no framework, DB driver or HTTP/JSON library.
 */
@AnalyzeClasses(packages = "com.company.report", importOptions = ImportOption.DoNotIncludeTests.class)
class CleanArchitectureTest {

    private static final String[] FRAMEWORKS_AND_DRIVERS = {
            "org.springframework..",
            "jakarta..",
            "javax.persistence..",
            "javax.sql..",
            "java.sql..",
            "org.postgresql..",
            "org.flywaydb..",
            "com.zaxxer.hikari..",
            "com.fasterxml.jackson.."
    };

    private static final String[] SHELL = {
            "com.company.report..adapter..",
            "com.company.report.bootstrap.."
    };

    @ArchTest
    static final ArchRule domainMustNotDependOnFrameworks =
            noClasses().that().resideInAPackage("com.company.report..domain..")
                    .should().dependOnClassesThat().resideInAnyPackage(FRAMEWORKS_AND_DRIVERS)
                    .because("domain is pure business logic (chung/02 rule 1)");

    @ArchTest
    static final ArchRule applicationMustNotDependOnFrameworks =
            noClasses().that().resideInAPackage("com.company.report..application..")
                    .should().dependOnClassesThat().resideInAnyPackage(FRAMEWORKS_AND_DRIVERS)
                    .because("use cases must be testable without Spring or a DB (chung/02 rule 1, 2)");

    @ArchTest
    static final ArchRule coreMustNotDependOnShell =
            noClasses().that().resideInAnyPackage(
                            "com.company.report..domain..",
                            "com.company.report..application..")
                    .should().dependOnClassesThat().resideInAnyPackage(SHELL)
                    .because("the core talks to adapters only through ports it declares itself");

    @ArchTest
    static final ArchRule domainMustNotDependOnApplication =
            noClasses().that().resideInAPackage("com.company.report..domain..")
                    .should().dependOnClassesThat().resideInAPackage("com.company.report..application..")
                    .because("domain is the innermost ring; application builds on it, not the reverse");

    // Only the shared kernel's own package (ScopePath, Ratio, ...), not shared.adapter.
    @ArchTest
    static final ArchRule sharedKernelMustStayPure =
            noClasses().that().resideInAPackage("com.company.report.shared")
                    .should().dependOnClassesThat().resideInAnyPackage(FRAMEWORKS_AND_DRIVERS)
                    .orShould().dependOnClassesThat().resideInAnyPackage(SHELL)
                    .because("value objects shared by J1 and J2 belong to the core");

    @ArchTest
    static final ArchRule boundedContextsMustBeFreeOfCycles =
            slices().matching("com.company.report.(*)..")
                    .should().beFreeOfCycles()
                    .because("fleet, identityreport, errorcase and telemetry must stay separable");
}
