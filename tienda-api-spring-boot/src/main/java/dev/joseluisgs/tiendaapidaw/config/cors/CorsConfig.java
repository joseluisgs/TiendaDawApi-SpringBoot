package dev.joseluisgs.tiendaapidaw.config.cors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/**
 * T24 — CORS con rutas reales y orígenes concretos.
 * <p>
 * Antes: {@code allowedOrigins("*")} sobre rutas que ni existen ({@code /rest/producto/**},
 * {@code /wss/**}). Ahora se declaran las rutas de verdad ({@code /v1/**}, {@code /graphql/**},
 * {@code /ws/**}) y los orígenes vienen de la propiedad {@code cors.allowed-origins}.
 * <p>
 * Si no se define ningún origen no se abre CORS: solo se permite el mismo origen.
 */
@Configuration
public class CorsConfig {

    /**
     * Lista separada por comas. Ej: {@code http://localhost:5173,https://tienda.ejemplo.com}
     */
    @Value("${cors.allowed-origins:}")
    private String allowedOrigins;

    @Bean
    public WebMvcConfigurer corsConfigurer() {
        return new WebMvcConfigurer() {

            @Override
            public void addCorsMappings(CorsRegistry registry) {
                String[] origins = Arrays.stream(allowedOrigins.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toArray(String[]::new);

                // Sin orígenes declarados no se abre CORS: solo mismo origen
                if (origins.length == 0) {
                    return;
                }

                // API REST (lectura y escritura)
                registry.addMapping("/v1/**")
                        .allowedOrigins(origins)
                        .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                        .allowedHeaders("Authorization", "Content-Type", "Accept", "X-Requested-With")
                        .maxAge(3600);

                // GraphQL (el preflight es OPTIONS)
                registry.addMapping("/graphql/**")
                        .allowedOrigins(origins)
                        .allowedMethods("POST", "GET", "OPTIONS")
                        .allowedHeaders("Authorization", "Content-Type", "Accept")
                        .maxAge(3600);

                // WebSocket de notificaciones
                registry.addMapping("/ws/**")
                        .allowedOrigins(origins)
                        .allowedMethods("GET", "POST", "OPTIONS")
                        .maxAge(3600);
            }
        };
    }
}
