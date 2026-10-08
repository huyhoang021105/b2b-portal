plugins {
    java
    id("org.springframework.boot") version "3.3.4"
    id("io.spring.dependency-management") version "1.1.6"
}

extra["testcontainers.version"] = "1.20.2"
extra["tomcat.version"] = "10.1.60"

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
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jdbc")

    // Database & Flyway
    runtimeOnly("org.postgresql:postgresql")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("net.javacrumbs.shedlock:shedlock-provider-jdbc-template:5.16.0")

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
