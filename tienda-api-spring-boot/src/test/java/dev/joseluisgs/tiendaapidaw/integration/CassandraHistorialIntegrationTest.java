package dev.joseluisgs.tiendaapidaw.integration;


import dev.joseluisgs.tiendaapidaw.config.cassandra.CassandraHistorialService;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.PreciosEstadisticasDto;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T51 + T52 — Cassandra de verdad (TestContainers).
 * <p>
 * Comprueba el esquema creado por {@code CassandraSchemaInitializer} y el
 * round-trip del histórico de precios que lee {@code /v1/estadisticas/precios}.
 * <p>
 * Es una clase aparte de {@code AbstractIntegrationTest} a propósito: solo aquí se
 * paga el arranque de la JVM de Cassandra (~30-60 s), el resto de integración sigue
 * siendo rápido.
 */
@Testcontainers
@SpringBootTest
@Tag("integration")
class CassandraHistorialIntegrationTest {

    /**
     * Imagen ya presente en local; el driver 4.x habla con 4.x sin problema.
     * <p>
     * La JVM de Cassandra tarda ~30-60 s en abrir el 9042 (y en el primer arranque,
     * más): por eso se le pone techo de memoria y un timeout de arranque amplio.
     */
    @Container
    static GenericContainer<?> cassandra = new GenericContainer<>("cassandra:4.1")
            .withExposedPorts(9042)
            .withEnv("MAX_HEAP_SIZE", "1G")
            .withEnv("HEAP_NEWSIZE", "256M")
            .withStartupTimeout(Duration.ofMinutes(4));

    @DynamicPropertySource
    static void propiedadesDeCassandra(DynamicPropertyRegistry registry) {
        registry.add("spring.cassandra.contact-points", cassandra::getHost);
        registry.add("spring.cassandra.port", () -> cassandra.getMappedPort(9042));
        // La JVM tarda en estar lista: el initializer reintenta mientras tanto
        registry.add("cassandra.schema.max-attempts", () -> "60");
        registry.add("cassandra.schema.delay-ms", () -> "2000");
    }

    @Autowired
    private CassandraHistorialService historial;

    @Test
    @DisplayName("El esquema está creado y el histórico hace round-trip (los más recientes primero)")
    void historialPrecios_haceRoundTrip() {
        long productoId = 999L;
        Instant desde = Instant.now().minus(1, ChronoUnit.DAYS);
        Instant hasta = Instant.now().plus(1, ChronoUnit.DAYS);

        historial.registrarPrecio(productoId, 100.0);
        historial.registrarPrecio(productoId, 120.0);

        Optional<List<PreciosEstadisticasDto.Punto>> puntos =
                historial.historialPrecios(productoId, desde, hasta);

        assertTrue(puntos.isPresent(), "Cassandra está levantado: la consulta tiene que volver");
        assertEquals(2, puntos.get().size(), "los dos precios registrados");
        // La tabla está ordenada por fecha DESC: primero el más reciente
        assertEquals(120.0, puntos.get().get(0).precio());
        assertEquals(100.0, puntos.get().get(1).precio());
    }

    @Test
    @DisplayName("Una consulta acotada en el tiempo no devuelve puntos fuera de ventana")
    void historialPrecios_respetaLaVentana() {
        Instant hasta = Instant.now().minus(30, ChronoUnit.DAYS);

        Optional<List<PreciosEstadisticasDto.Punto>> puntos =
                historial.historialPrecios(998L, Instant.now().minus(60, ChronoUnit.DAYS), hasta);

        assertTrue(puntos.isPresent());
        assertTrue(puntos.get().isEmpty(), "no hemos registrado nada en esa ventana");
    }

    @Test
    @DisplayName("El feed de actividad acepta escrituras (la tabla tiene TTL de 180 días)")
    void feedDeActividad_aceptaEscrituras() {
        historial.registrarVista(1L, 42L, "Nike Zapatillas");

        // No hay lectura pública del feed: comprobamos que la escritura no revienta
        // y que la sesión sigue viva
        assertTrue(historial.sesionDisponible().isPresent());
        assertFalse(historial.sesionDisponible().get().isClosed());
    }

    @Test
    @DisplayName("La sonda de disponibilidad ve el contenedor")
    void disponibilidad() {
        assertTrue(historial.disponible(), "el contenedor de Cassandra está expuesto en el puerto");
    }
}

