package dev.joseluisgs.tiendaapidaw.config.ratelimit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T27 — límite de intentos de login por IP en ventana deslizante.
 * <p>
 * Se prueba el interceptor directamente para no agotar el contador de la IP compartida
 * (127.0.0.1) que usan el resto de tests de integración.
 */
class SignInRateLimitInterceptorTest {

    private static final String IP = "203.0.113.7";

    @Test
    @DisplayName("Deja pasar hasta el máximo y responde 429 a partir del siguiente intento")
    void devuelve429AlSuperarElMaximo() throws Exception {
        SignInRateLimitInterceptor interceptor = new SignInRateLimitInterceptor(3, 60);

        MockHttpServletResponse response = new MockHttpServletResponse();
        for (int i = 0; i < 3; i++) {
            assertTrue(interceptor.preHandle(peticion(IP), response, null),
                    "El intento " + (i + 1) + " tendría que pasar");
        }

        assertFalse(interceptor.preHandle(peticion(IP), response, null),
                "El cuarto intento tiene que cortarse");

        assertEquals(429, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/problem+json"),
                "Tiene que responder ProblemDetail, ha devuelto " + response.getContentType());
        assertTrue(response.getContentAsString().contains("Too Many Requests"));
    }

    @Test
    @DisplayName("El límite es por IP: otra IP no se ve afectada")
    void elLimiteEsPorIp() throws Exception {
        SignInRateLimitInterceptor interceptor = new SignInRateLimitInterceptor(2, 60);
        MockHttpServletResponse response = new MockHttpServletResponse();

        interceptor.preHandle(peticion(IP), response, null);
        interceptor.preHandle(peticion(IP), response, null);
        assertFalse(interceptor.preHandle(peticion(IP), response, null));

        MockHttpServletResponse otra = new MockHttpServletResponse();
        assertTrue(interceptor.preHandle(peticion("198.51.100.9"), otra, null),
                "Una IP distinta no debería estar limitada");
        assertEquals(200, otra.getStatus());
    }

    private static MockHttpServletRequest peticion(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/auth/signin");
        request.setRemoteAddr(ip);
        return request;
    }
}
