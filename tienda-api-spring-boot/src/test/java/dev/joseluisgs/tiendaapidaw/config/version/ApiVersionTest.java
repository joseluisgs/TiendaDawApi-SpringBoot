package dev.joseluisgs.tiendaapidaw.config.version;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T43 — la versión se valida y se normaliza en un solo sitio.
 * <p>
 * Antes {@code api.version} se leía a pelo en 9 lugares sin comprobar nada: un valor
 * {@code api/v1} o {@code V1} desviaba rutas, seguridad, WebSocket y Swagger sin que
 * el arranque fallara.
 */
class ApiVersionTest {

    @Test
    @DisplayName("Una versión válida se queda igual: v1")
    void versionValida_seConserva() {
        ApiVersion apiVersion = new ApiVersion("v1");

        assertEquals("v1", apiVersion.getValue());
        assertEquals("/v1", apiVersion.getPath());
    }

    @Test
    @DisplayName("Se normaliza la barra inicial y los espacios: /v1  y  v2  -> v1 / v2")
    void versionConBarra_seNormaliza() {
        assertEquals("v1", new ApiVersion("/v1").getValue());
        assertEquals("v2", new ApiVersion("  v2  ").getValue());
        assertEquals("/v1", new ApiVersion("//v1").getPath());
    }

    @Test
    @DisplayName("Un valor inválido hace fallar el arranque en vez de desviar la API")
    void versionInvalida_lanzaIllegalState() {
        String[] invalidas = {"api/v1", "V1", "1", "v", "", "v1.0", "version1"};

        for (String invalida : invalidas) {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> new ApiVersion(invalida),
                    "'" + invalida + "' tendría que ser inválida");
            assertTrue(error.getMessage().contains("api.version invalida"),
                    "El mensaje tiene que decir qué property está mal: " + error.getMessage());
        }
    }

    @Test
    @DisplayName("Una versión nula también revienta")
    void versionNula_lanzaIllegalState() {
        assertThrows(IllegalStateException.class, () -> new ApiVersion(null));
    }
}
