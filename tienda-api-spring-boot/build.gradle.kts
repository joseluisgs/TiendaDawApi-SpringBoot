import org.gradle.api.tasks.testing.logging.TestLogEvent

plugins {
    java // Plugin de Java
    id("org.springframework.boot") version "4.2.1" // Plugin de Spring Boot 4
    id("io.spring.dependency-management") version "1.1.7" // Plugin de gestión de dependencias de Spring
    id("jacoco") // Plugin de Jacoco para test de cobertura
}

group = "dev.joseluisgs"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25) // Versión de Java 25 para el toolchain
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // ------------------------------------------------------------------
    // Starters de aplicación (Boot 4: spring-boot-starter-web -> webmvc)
    // ------------------------------------------------------------------
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-data-mongodb")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-cache")
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("org.springframework.boot:spring-boot-starter-websocket")
    implementation("org.springframework.boot:spring-boot-starter-graphql")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    // T26: /actuator/health es la base del automation (modo auto y externo)
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    // Fase 8 (T47): serie histórica de precios y feed de actividad
    implementation("org.springframework.boot:spring-boot-starter-data-cassandra")

    // NOTA: se elimina thymeleaf-extras-springsecurity6: ninguna plantilla usa sec:*
    // y ese artefacto está atado a Spring Security 6 (incompatible con Security 7 de Boot 4).

    // Database Drivers
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("com.h2database:h2")

    // JWT - using Auth0 JWT
    implementation("com.auth0:java-jwt:4.4.0")

    // Swagger/OpenAPI: springdoc 3.x es la línea compatible con Boot 4
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.3.1")

    // Lombok
    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")

    // WebSocket (lo aporta el starter, se mantienen por uso directo de las APIs)
    implementation("org.springframework:spring-websocket")
    implementation("org.springframework:spring-messaging")

    // NOTA (T9): fuera jackson-datatype-jsr310 y jackson-dataformat-xml de com.fasterxml.
    // Boot 4 usa Jackson 3 (tools.jackson.*), que trae el soporte de java.time integrado.
    // El soporte XML no se usaba en ningún punto del código.

    // ------------------------------------------------------------------
    // Test: starters modulares de Boot 4 (reemplazan a spring-boot-starter-test)
    // ------------------------------------------------------------------
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-cache-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-mongodb-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
    testImplementation("org.springframework.boot:spring-boot-starter-graphql-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    // Testcontainers 2.x: las coordenadas nuevas llevan prefijo testcontainers-
    // y la versión la gestiona el BOM de Spring Boot (vía spring-boot-testcontainers)
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-mongodb")

    // MongoDB embebido en la JVM (opción sin Docker)
    testImplementation("de.flapdoodle.embed:de.flapdoodle.embed.mongo:4.11.0")

    // Mockito
    testImplementation("org.mockito:mockito-core")
    testImplementation("org.mockito:mockito-junit-jupiter")
}

tasks.withType<Test> {
    testLogging {
        events(TestLogEvent.PASSED, TestLogEvent.SKIPPED, TestLogEvent.FAILED)
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = false
    }
}

// T30: los tests de integración se separan por TAG, no por nombre de clase (antes el filtro
// por nombre se aplicaba también a la task integrationTest y no ejecutaba NADA).
// `test` y por tanto `check` no los ejecuta: requieren Docker/TestContainers.
tasks.test {
    useJUnitPlatform {
        excludeTags("integration")
    }
}

// Create separate task for integration tests
val integrationTest = tasks.register<Test>("integrationTest") {
    description = "Runs integration tests with TestContainers"
    group = "verification"

    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath

    useJUnitPlatform {
        includeTags("integration")
    }

    testLogging {
        events(TestLogEvent.PASSED, TestLogEvent.SKIPPED, TestLogEvent.FAILED)
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }

    shouldRunAfter(tasks.test)
}

// Jacoco configuration
jacoco {
    toolVersion = "0.8.13" // 0.8.11 no instrumenta las class files de Java 25
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)

    reports {
        xml.required.set(true)
        csv.required.set(true)
        html.required.set(true)
        html.outputLocation.set(layout.buildDirectory.dir("reports/jacoco"))
    }

    classDirectories.setFrom(
        files(classDirectories.files.map {
            fileTree(it) {
                exclude(
                    "**/config/**",
                    "**/dto/**",
                    "**/exceptions/**",
                    "**/TiendaApiSpringBootApplication**"
                )
            }
        })
    )
}

tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.jacocoTestReport)

    violationRules {
        // T12 + D7 + D34: con JaCoCo 0.8.13 el umbral se aplica DE VERDAD sobre Java 25.
        // Dato real medido en la Fase 1 (Boot 4.2.1): 52% lineas / 34% ramas.
        // Fijamos el umbral por debajo de lo medido para que `gradlew build` no se rompa,
        // y lo subimos en la Fase 5 (T34/T35) a medida que se añadan tests.
        // Umbral objetivo final: 75% lineas / 70% ramas (ver seccion 9).
        rule {
            limit {
                minimum = "0.50".toBigDecimal()
                counter = "LINE"
            }
        }
        rule {
            limit {
                minimum = "0.30".toBigDecimal()
                counter = "BRANCH"
            }
        }
    }

    classDirectories.setFrom(
        files(classDirectories.files.map {
            fileTree(it) {
                exclude(
                    "**/config/**",
                    "**/dto/**",
                    "**/exceptions/**",
                    "**/TiendaApiSpringBootApplication**"
                )
            }
        })
    )
}

tasks.check {
    dependsOn(tasks.jacocoTestCoverageVerification)
}
