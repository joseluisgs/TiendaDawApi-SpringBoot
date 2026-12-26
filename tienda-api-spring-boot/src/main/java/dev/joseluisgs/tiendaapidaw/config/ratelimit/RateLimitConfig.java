package dev.joseluisgs.tiendaapidaw.config.ratelimit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * T27 — registra el límite de intentos de login solo sobre el signin.
 */
@Configuration
public class RateLimitConfig implements WebMvcConfigurer {

    private final SignInRateLimitInterceptor signInRateLimitInterceptor;

    @Value("${api.version}")
    private String apiVersion;

    public RateLimitConfig(SignInRateLimitInterceptor signInRateLimitInterceptor) {
        this.signInRateLimitInterceptor = signInRateLimitInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(signInRateLimitInterceptor)
                .addPathPatterns("/" + apiVersion + "/auth/signin");
    }
}
