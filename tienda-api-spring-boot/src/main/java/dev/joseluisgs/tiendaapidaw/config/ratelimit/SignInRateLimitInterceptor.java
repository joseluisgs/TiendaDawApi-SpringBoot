package dev.joseluisgs.tiendaapidaw.config.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * T27 — límite de intentos de login.
 * <p>
 * Ventana deslizante por IP sobre {@code /v1/auth/signin}: si se supera el número de
 * intentos en la ventana configurada se responde <b>429 Too Many Requests</b>.
 * <p>
 * OJO: en producción detrás de un proxy hay que leer {@code X-Forwarded-For} o todas las
 * peticiones contarían como una sola (la IP del proxy). Aquí se usa la IP remota directa.
 */
@Component
@Slf4j
public class SignInRateLimitInterceptor implements HandlerInterceptor {

    private static final int MAX_POR_DEFECTO = 10;

    private final int maxAttempts;
    private final long windowMillis;
    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();

    public SignInRateLimitInterceptor(
            @Value("${security.signin.rate-limit.max-attempts:10}") int maxAttempts,
            @Value("${security.signin.rate-limit.window-seconds:60}") long windowSeconds) {
        this.maxAttempts = maxAttempts > 0 ? maxAttempts : MAX_POR_DEFECTO;
        this.windowMillis = Math.max(1, windowSeconds) * 1000L;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String key = request.getRemoteAddr();
        long now = System.currentTimeMillis();

        Deque<Long> ventanas = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (ventanas) {
            // Sacamos los intentos que ya han salido de la ventana
            while (!ventanas.isEmpty() && ventanas.peekFirst() < now - windowMillis) {
                ventanas.pollFirst();
            }
            if (ventanas.size() >= maxAttempts) {
                log.warn("Rate limit de login alcanzado para {}: {} intentos en {}s",
                        key, ventanas.size(), windowMillis / 1000);
                writeTooManyRequests(response);
                return false;
            }
            ventanas.addLast(now);
        }
        return true;
    }

    private void writeTooManyRequests(HttpServletResponse response) throws IOException {
        response.setStatus(429);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"https://tools.ietf.org/html/rfc6585#section-4\","
                + "\"title\":\"Too Many Requests\",\"status\":429,"
                + "\"detail\":\"Demasiados intentos de acceso, prueba mas tarde\"}");
    }
}
