package dev.joseluisgs.tiendaapidaw.config.ratelimit;

import dev.joseluisgs.tiendaapidaw.config.version.ApiVersion;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * T27 — registra el límite de intentos de login solo sobre el signin.
 * T43 — la ruta sale del bean ApiVersion (versión validada y normalizada).
 */
@Configuration
public class RateLimitConfig implements WebMvcConfigurer {

    private final SignInRateLimitInterceptor signInRateLimitInterceptor;
    private final ApiVersion apiVersion;

    public RateLimitConfig(SignInRateLimitInterceptor signInRateLimitInterceptor, ApiVersion apiVersion) {
        this.signInRateLimitInterceptor = signInRateLimitInterceptor;
        this.apiVersion = apiVersion;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(signInRateLimitInterceptor)
                .addPathPatterns(apiVersion.getPath() + "/auth/signin");
    }
}
