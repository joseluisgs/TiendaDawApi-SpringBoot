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

/**
 * Clase base de los tests de integración (tag {@code integration}).
 *
 * Proporciona la arquitectura híbrida en contenedor:
 * - PostgreSQL: Productos, Categorías, Usuarios (JPA)
 * - MongoDB: Pedidos (MongoRepository)
 * - Redis: Cache y sesiones
 *
 * T30 — dos decisiones importantes:
 * <ul>
 *   <li><b>Contenedores como singletons de JVM</b>: se arrancan en un bloque estático y NO se
 *   usan {@code @Testcontainers}/{@code @Container}, porque esa extensión arranca y PARA los
 *   contenedores al final de <b>cada</b> clase. Con 3 clases, los pools de las clases
 *   siguientes apuntaban a contenedores ya muertos (minutos de "connection refused").</li>
 *   <li><b>Perfil {@code test} declarado aquí</b> para que las 3 clases compartan UN SOLO
 *   contexto. El perfil dev traía {@code H2Dialect} y {@code spring.sql.init.mode=always}
 *   (data.sql contra un PostgreSQL recién creado).</li>
 * </ul>
 */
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

        // MongoDB para Pedidos. OJO (D42): Spring Boot 4 movió la conexión a spring.mongodb.*
        // (spring.data.mongodb.uri ya NO se lee para conectar) — de ahí el localhost:27017.
        registry.add("spring.mongodb.uri", () ->
                "mongodb://" + mongoDb.getHost() + ":" + mongoDb.getMappedPort(27017) + "/tienda_test?directConnection=true");
        registry.add("spring.mongodb.database", () -> "tienda_test");

        // Redis para cache (T30: el prefijo obsoleto era spring.redis.*, el real es spring.data.redis.*)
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
