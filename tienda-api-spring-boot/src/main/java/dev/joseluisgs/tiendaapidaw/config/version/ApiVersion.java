package dev.joseluisgs.tiendaapidaw.config.version;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * T43 — única fuente de verdad de la versión de la API (V2 y V5 de la §4).
 * <p>
 * Antes la property {@code api.version} se leía a pelo con {@code @Value} en 9 sitios
 * (5 controladores, seguridad, rate limit, Swagger y WebSocket) sin validar: un valor
 * como {@code api/v1}, {@code V1} o {@code 1} desvía TODA la API y su autorización sin
 * que el arranque fallara.
 * <p>
 * La validación y la normalización son estáticas ({@link #normalizar(String)}) para que
 * las usen también el {@link ApiVersionEnvironmentPostProcessor} (que normaliza la
 * property ANTES de que la lean los {@code @RequestMapping}) y este bean.
 */
@Component("apiVersion")
public class ApiVersion {

    private static final String PATRON = "v\\d+";

    private final String value;

    public ApiVersion(@Value("${api.version}") String valor) {
        this.value = normalizar(valor);
    }

    /**
     * Recorta espacios y barras iniciales y exige el patrón {@code v1}, {@code v2}...
     *
     * @param valor valor crudo de la property
     * @return versión normalizada sin barra inicial
     * @throws IllegalStateException si no cumple el patrón (el arranque falla)
     */
    public static String normalizar(String valor) {
        String normalizado = valor == null ? "" : valor.trim();
        while (normalizado.startsWith("/")) {
            normalizado = normalizado.substring(1);
        }
        if (!normalizado.matches(PATRON)) {
            throw new IllegalStateException(
                    "api.version invalida: '" + valor + "'. Tiene que ser v1, v2... "
                            + "(se admite la barra inicial: /v1). Variables: API_VERSION");
        }
        return normalizado;
    }

    /** Versión normalizada, sin barra inicial: {@code v1}. */
    public String getValue() {
        return value;
    }

    /** Ruta de la API con la versión: {@code /v1}. */
    public String getPath() {
        return "/" + value;
    }

    @Override
    public String toString() {
        return value;
    }
}
