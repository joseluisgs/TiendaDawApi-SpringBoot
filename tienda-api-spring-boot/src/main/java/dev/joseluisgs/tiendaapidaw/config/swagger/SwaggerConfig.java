package dev.joseluisgs.tiendaapidaw.config.swagger;

import dev.joseluisgs.tiendaapidaw.config.version.ApiVersion;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * T44 — Swagger alineado con la API (V4 y V5 de la §4):
 * <ul>
 *   <li>el grupo cubre <b>toda</b> la API versionada, no solo productos;</li>
 *   <li>{@code Info.version} sale de la MISMA fuente que las rutas ({@code ApiVersion});</li>
 *   <li>un solo {@code externalDocs} (antes había dos y el segundo pisaba al primero).</li>
 * </ul>
 */
@Configuration
class SwaggerConfig {

    private final ApiVersion apiVersion;

    SwaggerConfig(ApiVersion apiVersion) {
        this.apiVersion = apiVersion;
    }

    // Añadimos la configuración de JWT
    private SecurityScheme createAPIKeyScheme() {
        return new SecurityScheme().type(SecurityScheme.Type.HTTP)
                .bearerFormat("JWT")
                .scheme("bearer");
    }

    @Bean
    OpenAPI apiInfo() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("API REST Tienda Spring Boot DAW 2025/2026")
                                .version(apiVersion.getValue())
                                .description("API de ejemplo del curso Desarrollo de un API REST con Spring Boot para 2º DAW. 2025/2026")
                                .termsOfService("https://joseluisgs.dev/docs/license/")
                                .license(
                                        new License()
                                                .name("CC BY-NC-SA 4.0")
                                                .url("https://joseluisgs.dev/docs/license/")
                                )
                                .contact(
                                        new Contact()
                                                .name("José Luis González Sánchez")
                                                .email("joseluis.gonzales@iesluisvives.org")
                                                .url("https://joseluisgs.dev")
                                )

                )
                .externalDocs(
                        new ExternalDocumentation()
                                .description("Documentación del Proyecto")
                                .url("https://github.com/joseluisgs/DesarrolloWebEntornosServidor-02-2023-2024")
                )
                // Añadimos la seguridad JWT
                .addSecurityItem(new SecurityRequirement().
                        addList("Bearer Authentication"))
                .components(new Components().addSecuritySchemes
                        ("Bearer Authentication", createAPIKeyScheme()));
    }


    @Bean
    GroupedOpenApi httpApi() {
        return GroupedOpenApi.builder()
                .group("https")
                // T44: TODA la API versionada (auth, categorias, pedidos, productos, storage y users)
                .pathsToMatch(apiVersion.getPath() + "/**")
                .displayName("API Tienda Spring Boot DAW 2025/2026")
                .build();
    }
}