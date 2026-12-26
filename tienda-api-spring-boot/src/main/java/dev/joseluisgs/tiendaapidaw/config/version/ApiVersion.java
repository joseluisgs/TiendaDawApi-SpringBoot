package dev.joseluisgs.tiendaapidaw.config.version;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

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
