package dev.joseluisgs.tiendaapidaw;

import org.hibernate.dialect.PostgreSQLDialect;
import org.junit.jupiter.api.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Tag("integration")
public abstract class AbstractIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(AbstractIntegrationTest.class);

    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16")
            .withDatabaseName("tienda_test")
            .withUsername("test_user")
            .withPassword("test_pass");

    static final MongoDBContainer mongoDb = new MongoDBContainer("mongo:7");

    static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    static {
        postgres.start();
        mongoDb.start();
        redis.start();
        log.info("TestContainers iniciados:");
        log.info("PostgreSQL: {}", postgres.getJdbcUrl());
        log.info("MongoDB: {}", mongoDb.getConnectionString());
        log.info("Redis: {}:{}", redis.getHost(), redis.getFirstMappedPort());
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        // PostgreSQL para JPA
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.database-platform", () -> PostgreSQLDialect.class.getName());

        // (spring.data.mongodb.uri ya NO se lee para conectar) — de ahí el localhost:27017.
        registry.add("spring.mongodb.uri", () ->
                "mongodb://" + mongoDb.getHost() + ":" + mongoDb.getMappedPort(27017) + "/tienda_test?directConnection=true");
        registry.add("spring.mongodb.database", () -> "tienda_test");

        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", redis::getFirstMappedPort);

        // Esquema: Hibernate lo crea, no data.sql (el perfil dev lo lanzaría sin esquema)
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.jpa.show-sql", () -> "false");
        registry.add("spring.sql.init.mode", () -> "never");

        // Sin SSL en integración: fuera del perfil dev la password del keystore viene vacía
        registry.add("server.ssl.enabled", () -> "false");
        registry.add("server.port", () -> "0");
    }
}
