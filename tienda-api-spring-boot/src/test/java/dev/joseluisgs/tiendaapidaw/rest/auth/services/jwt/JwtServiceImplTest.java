package dev.joseluisgs.tiendaapidaw.rest.auth.services.jwt;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Base64;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T20 — la firma del JWT tiene que verificar, no solo decodificar.
 * <p>
 * Antes se usaba JWT.decode(), que no comprueba ni la firma ni la expiración:
 * bastaba con fabricar un token con cualquier cabecera para pasar por autenticado.
 */
class JwtServiceImplTest {

    private static final String SECRETO = "secreto-de-prueba-para-el-test";
    private static final String OTRO_SECRETO = "secreto-diferente-atacante";

    private JwtServiceImpl jwtService;
    private UserDetails admin;

    @BeforeEach
    void setUp() {
        jwtService = new JwtServiceImpl();
        ReflectionTestUtils.setField(jwtService, "jwtSigningKey", SECRETO);
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 3600L);
        ReflectionTestUtils.setField(jwtService, "activeProfiles", "dev");

        admin = User.withUsername("admin").password("x").authorities("ROLE_ADMIN").build();
    }

    @Test
    @DisplayName("Un token firmado con nuestro secreto se lee correctamente")
    void extractUserName_tokenValido_devuelveElUsuario() {
        String token = jwtService.generateToken(admin);

        assertEquals("admin", jwtService.extractUserName(token));
    }

    @Test
    @DisplayName("Un token firmado con OTRO secreto se rechaza (T20)")
    void extractUserName_tokenForjado_lanzaJWTVerificationException() {
        String forjado = JWT.create()
                .withSubject("admin")
                .withIssuedAt(new Date())
                .withExpiresAt(new Date(System.currentTimeMillis() + 3_600_000))
                .sign(Algorithm.HMAC512(Base64.getEncoder().encode(OTRO_SECRETO.getBytes())));

        assertThrows(JWTVerificationException.class, () -> jwtService.extractUserName(forjado));
    }

    @Test
    @DisplayName("Un token caducado se rechaza aunque la firma sea buena (T20)")
    void extractUserName_tokenCaducado_lanzaJWTVerificationException() {
        String caducado = JWT.create()
                .withSubject("admin")
                .withIssuedAt(new Date(System.currentTimeMillis() - 7_200_000))
                .withExpiresAt(new Date(System.currentTimeMillis() - 3_600_000))
                .sign(Algorithm.HMAC512(Base64.getEncoder().encode(SECRETO.getBytes())));

        assertThrows(JWTVerificationException.class, () -> jwtService.extractUserName(caducado));
    }

    @Test
    @DisplayName("isTokenValid solo da true si firma, usuario y expiración cuadran")
    void isTokenValid_compruebaFirmaYUsuario() {
        String token = jwtService.generateToken(admin);

        assertTrue(jwtService.isTokenValid(token, admin));

        UserDetails pepe = User.withUsername("pepe").password("x").authorities("ROLE_USER").build();
        assertFalse(jwtService.isTokenValid(token, pepe));
    }
}
