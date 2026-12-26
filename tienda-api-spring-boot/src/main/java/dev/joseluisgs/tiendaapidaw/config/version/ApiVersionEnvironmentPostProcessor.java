package dev.joseluisgs.tiendaapidaw.config.version;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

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
