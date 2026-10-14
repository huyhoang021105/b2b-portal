import org.gradle.language.jvm.tasks.ProcessResources
import java.security.MessageDigest

plugins {
    java
    id("org.springframework.boot") version "3.3.4"
    id("io.spring.dependency-management") version "1.1.6"
}

extra["testcontainers.version"] = "1.20.2"
extra["tomcat.version"] = "10.1.60"
// CVE-2026-75595 (VinSOC Trivy blacklist): lettuce-core (spring-boot-starter-data-redis)
// pulls Netty; Boot 3.3.4 manages 4.1.113.Final. Drop once Boot manages >= 4.1.137.
extra["netty.version"] = "4.1.137.Final"

group = "com.company"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // Spring Boot Starters
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("io.micrometer:micrometer-registry-prometheus")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
    // Report cache (Lettuce); every call has a short timeout and falls back to PostgreSQL.
    implementation("org.springframework.boot:spring-boot-starter-data-redis")

    // Database & Flyway
    runtimeOnly("org.postgresql:postgresql")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("net.javacrumbs.shedlock:shedlock-provider-jdbc-template:5.16.0")

    // Parquet export for the Data team (COPY ... TO ... (FORMAT PARQUET)), in-process, no server
    implementation("org.duckdb:duckdb_jdbc:1.3.2.0")

    // JSON log lines (one object per line, MDC traceId included)
    implementation("net.logstash.logback:logstash-logback-encoder:8.0")

    // Testing
    testImplementation(platform("org.testcontainers:testcontainers-bom:1.20.2"))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")

    // ArchUnit (Clean Architecture rule enforcement)
    testImplementation("com.tngtech.archunit:archunit-junit5:1.3.0")

    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Package an owner-neutral B1 for new report databases without changing historical V1.
val reportBaseline = layout.buildDirectory.file("generated-report-baseline/db/migration/B1__source_schemas.sql")
val generateReportBaseline = tasks.register("generateReportBaseline") {
    val source = layout.projectDirectory.file("src/main/resources/db/migration/V1__source_schemas.sql")
    inputs.file(source)
    inputs.property("baselineFormatVersion", 1)
    outputs.file(reportBaseline)
    doLast {
        val bytes = source.asFile.readBytes()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(digest == "f7bf282370323919774cf7d33540c67491f82983cd02eabebde66b431339ece0") {
            "V1 changed; do not silently regenerate an applied B1"
        }
        var sql = bytes.toString(Charsets.UTF_8)
        fun remove(pattern: String, expected: Int, replacement: String = "") {
            val regex = Regex(pattern)
            check(regex.findAll(sql).count() == expected) { "Unexpected B1 removal count: $pattern" }
            sql = regex.replace(sql, replacement)
        }
        remove("(?im)^alter\\s+(?:table|function|type|sequence)\\b[^;]*?\\bowner\\s+to\\s+b2b_portal\\s*;\\s*", 65)
        remove("(?s)-- Application roles required by source schemas\\nDO \\$\\$.*?END \\$\\$;", 1,
            "-- Database roles are provisioned separately from the report schema.")
        remove("(?im)^grant\\b[^;]*\\bto\\s+portal_\\w+\\s*;\\s*", 70)
        // Removing only TO would broaden USING (true) to PUBLIC when RLS is enabled.
        remove("(?im)^create policy ura_casbin_loader_select_policy\\b[^;]*;\\s*", 1)
        check(!Regex("(?i)\\b(owner\\s+to|create\\s+role|portal_casbin_loader)\\b").containsMatchIn(sql))
        sql = sql.replace("-- V1__source_schemas.sql:", "-- B1__source_schemas.sql:")
        val baselineDigest = MessageDigest.getInstance("SHA-256").digest(sql.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        check(baselineDigest == "2fac5230e652c9b0c3b5743008d717058901c4ba255bebb5902bb92f4412b505") {
            "B1 output changed; use a new baseline version instead of rewriting B1"
        }
        val target = reportBaseline.get().asFile
        target.parentFile.mkdirs()
        target.writeText(sql, Charsets.UTF_8)
    }
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(generateReportBaseline)
    from(layout.buildDirectory.dir("generated-report-baseline"))
}

tasks.withType<Test> {
    dependsOn(tasks.named("bootJar"))
    useJUnitPlatform()
    environment("DOCKER_API_VERSION", "1.44")
    environment("J2_ARTIFACT_DIR", System.getenv("J2_ARTIFACT_DIR") ?: layout.buildDirectory.dir("w4-artifacts").get().asFile.absolutePath)
    systemProperty("docker.client.api.version", "1.44")
    inputs.files(fileTree("client-generator") { include("*.py") }, file("bench/aggregate_b1.py"))
        .withPropertyName("benchmarkSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("grafana/provisioning/dashboards") { include("*.json") })
        .withPropertyName("dashboardSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // Golden/seed tests read answers outside src/. Declared as inputs so that editing an answer
    // re-runs the tests instead of Gradle reusing an up-to-date result.
    inputs.files(fileTree("client-generator") { include("ground_truth_*", "seed_reference.sql") })
        .withPropertyName("groundTruthFiles")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

// Opt-in measurement: own containers, real HTTP, ingest, Redis outage/recovery.
tasks.register<JavaExec>("benchmarkJ2Week5") {
    dependsOn(tasks.named("testClasses"), tasks.named("bootJar"))
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.company.report.bench.J2Week5Benchmark")
    environment("DOCKER_API_VERSION", "1.44")
    systemProperty("docker.client.api.version", "1.44")
}
