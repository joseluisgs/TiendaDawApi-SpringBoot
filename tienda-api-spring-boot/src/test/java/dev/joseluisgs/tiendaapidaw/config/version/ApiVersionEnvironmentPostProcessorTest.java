package dev.joseluisgs.tiendaapidaw.config.version;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.mock.env.MockEnvironment;

import java.io.InputStream;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T43 — la normalización de {@code api.version} ocurre en el Environment, antes de que
 * la lean los {@code @RequestMapping} (que solo entienden {@code ${...}}, no SpEL).
 */
class ApiVersionEnvironmentPostProcessorTest {

    private final ApiVersionEnvironmentPostProcessor procesador = new ApiVersionEnvironmentPostProcessor();

    @Test
    @DisplayName("Está registrado en META-INF/spring.factories (si no, no se ejecutaría)")
    void estaRegistradoEnSpringFactories() throws Exception {
        // Ojo: loadFactories() no vale aquí, porque también intenta instanciar el
        // CloudFoundryVcapEnvironmentPostProcessor de Boot, que necesita un DeferredLogFactory.
        Properties factories = new Properties();
        try (InputStream entrada = getClass().getClassLoader()
                .getResourceAsStream("META-INF/spring.factories")) {
            assertNotNull(entrada, "No existe META-INF/spring.factories en el classpath");
            factories.load(entrada);
        }

        String registradas = factories.getProperty(EnvironmentPostProcessor.class.getName(), "");
        assertTrue(registradas.contains(ApiVersionEnvironmentPostProcessor.class.getName()),
                "Falta el registro de ApiVersionEnvironmentPostProcessor: " + registradas);
    }

    @Test
    @DisplayName("Deja api.version ya normalizada en el Environment: /v1 -> v1")
    void normalizaLaProperty() {
        MockEnvironment environment = new MockEnvironment().withProperty("api.version", "/v1");

        procesador.postProcessEnvironment(environment, null);

        assertEquals("v1", environment.getProperty("api.version"),
                "La property tiene que quedar sin barra para que las rutas salgan /v1/...");
    }

    @Test
    @DisplayName("Una versión inválida revienta el arranque en el propio Environment")
    void versionInvalidaRevienta() {
        MockEnvironment environment = new MockEnvironment().withProperty("api.version", "api/v1");

        assertThrows(IllegalStateException.class,
                () -> procesador.postProcessEnvironment(environment, null));
    }

    @Test
    @DisplayName("Si la property no existe, no hace nada (no toca el resto del Environment)")
    void sinProperty_noHaceNada() {
        MockEnvironment environment = new MockEnvironment();

        procesador.postProcessEnvironment(environment, null);

        assertEquals(null, environment.getProperty("api.version"));
    }
}
