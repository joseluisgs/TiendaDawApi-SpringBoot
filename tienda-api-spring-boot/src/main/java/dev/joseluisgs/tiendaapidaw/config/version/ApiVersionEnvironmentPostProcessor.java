package dev.joseluisgs.tiendaapidaw.config.version;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * T43 — normaliza y valida {@code api.version} ANTES de que la lea nadie.
 * <p>
 * Los {@code @RequestMapping} solo resuelven placeholders ({@code ${...}}), no SpEL, así
 * que la normalización tiene que ocurrir en el propio Environment: este post-procesador
 * deja la property ya limpia ({@code /v1} → {@code v1}) en una fuente de máxima
 * prioridad y <b>revienta el arranque</b> si el valor no es válido.
 * <p>
 * Registrado en {@code META-INF/spring.factories}. Orden {@code LOWEST_PRECEDENCE} para
 * que corra después de cargar {@code application*.properties}.
 */
public class ApiVersionEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String NOMBRE_FUENTE = "apiVersionNormalizada";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String valor = environment.getProperty("api.version");
        if (valor == null) {
            return;
        }
        String normalizado = ApiVersion.normalizar(valor);
        environment.getPropertySources().addFirst(
                new MapPropertySource(NOMBRE_FUENTE, Map.of("api.version", normalizado)));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
