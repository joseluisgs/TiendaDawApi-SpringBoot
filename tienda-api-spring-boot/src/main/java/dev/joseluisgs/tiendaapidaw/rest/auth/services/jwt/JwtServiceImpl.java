package dev.joseluisgs.tiendaapidaw.rest.auth.services.jwt;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Servicio de JWT
 */
@Service
@Slf4j
public class JwtServiceImpl implements JwtService {
    @Value("${jwt.secret:}")
    private String jwtSigningKey;

    @Value("${jwt.expiration}")
    private Long jwtExpiration;

    @Value("${spring.profiles.active:}")
    private String activeProfiles;

    /**
     * T21 — el secreto ya no viaja en el repositorio, se pide por variable de entorno (JWT_SECRET).
     * <ul>
     *   <li><b>prod</b>: sin JWT_SECRET no se arranca (falla rápido y claro)</li>
     *   <li><b>dev/test</b>: si no está, se genera un secreto efímero para esa sesión, así que
     *       no hace falta exportar nada para desarrollar y no queda ningún secreto en git</li>
     * </ul>
     */
    @PostConstruct
    void checkSigningKey() {
        if (StringUtils.hasText(jwtSigningKey)) {
            return;
        }
        if (activeProfiles != null && activeProfiles.contains("prod")) {
            throw new IllegalStateException(
                    "JWT_SECRET no esta definido. Genera uno (p. ej. openssl rand -base64 64) y "
                            + "exportalo como variable de entorno antes de arrancar en produccion.");
        }
        byte[] random = new byte[64];
        new SecureRandom().nextBytes(random);
        jwtSigningKey = Base64.getEncoder().encodeToString(random);
        log.warn("JWT_SECRET no definido: generado un secreto efimero para esta sesion. "
                + "Los tokens emitidos no sobreviviran al reinicio.");
    }

    /**
     * Extrae el nombre de usuario del token
     * <p>
     * T20: se verifica la FIRMA (HMAC512) y la expiración antes de leer ningún claim.
     * Antes se usaba JWT.decode(), que solo decodifica: cualquier token forjado valía.
     *
     * @param token token
     * @return nombre de usuario
     * @throws com.auth0.jwt.exceptions.JWTVerificationException si la firma no vale o ha expirado
     */
    @Override
    public String extractUserName(String token) {
        log.debug("Extrayendo el usuario del token (firma y expiración verificadas)");
        return extractClaim(token, DecodedJWT::getSubject);
    }

    /**
     * Genera un token
     *
     * @param userDetails Detalles del usuario
     * @return token
     */
    @Override
    public String generateToken(UserDetails userDetails) {
        log.info("Generating token for user " + userDetails.getUsername());
        return generateToken(new HashMap<>(), userDetails);
    }

    /**
     * Comprueba que el token es válido para ese usuario
     * <p>
     * T20: la firma y la expiración las comprueba ya extractClaim() con JWT.require(...).verify()
     *
     * @param token       token
     * @param userDetails Detalles del usuario
     * @return true si la firma, el usuario y la expiración son correctos
     */
    @Override
    public boolean isTokenValid(String token, UserDetails userDetails) {
        log.debug("Validando el token para el usuario {}", userDetails.getUsername());
        final String userName = extractUserName(token);
        return (userName.equals(userDetails.getUsername())) && !isTokenExpired(token);
    }

    /**
     * Decodifica el token VERIFICANDO su firma y su expiración
     *
     * @param token           token
     * @param claimsResolvers Detalles del usuario
     * @return token
     * @throws com.auth0.jwt.exceptions.JWTVerificationException si la firma o la expiración no valen
     */
    private <T> T extractClaim(String token, Function<DecodedJWT, T> claimsResolvers) {
        final DecodedJWT decodedJWT = JWT.require(Algorithm.HMAC512(getSigningKey()))
                .build()
                .verify(token);
        return claimsResolvers.apply(decodedJWT);
    }

    /**
     * Genera un token con datos extra
     *
     * @param extraClaims Datos extra
     * @param userDetails Detalles del usuario
     * @return token
     */
    private String generateToken(Map<String, Object> extraClaims, UserDetails userDetails) {
        // Preparamos el token
        Algorithm algorithm = Algorithm.HMAC512(getSigningKey());
        Date now = new Date();
        Date expirationDate = new Date(now.getTime() + (1000 * jwtExpiration));

        return JWT.create()
                .withHeader(createHeader())
                .withSubject(userDetails.getUsername())
                .withIssuedAt(now)
                .withExpiresAt(expirationDate)
                .withClaim("extraClaims", extraClaims)
                .sign(algorithm);
    }

    /**
     * Comprueba si el token ha expirado
     *
     * @param token token
     * @return true si ha expirado
     */
    private boolean isTokenExpired(String token) {
        Date expirationDate = extractExpiration(token);
        return expirationDate.before(new Date());
    }

    /**
     * Extrae la fecha de expiración del token
     *
     * @param token token
     * @return fecha de expiración
     */
    private Date extractExpiration(String token) {
        return extractClaim(token, DecodedJWT::getExpiresAt);
    }

    /**
     * Crea el encabezado del token
     *
     * @return encabezado del token
     */
    private Map<String, Object> createHeader() {
        Map<String, Object> header = new HashMap<>();
        header.put("typ", "JWT");
        return header;
    }

    /**
     * Obtiene la clave de firma
     *
     * @return clave de firma
     */
    private byte[] getSigningKey() {
        return Base64.getEncoder().encode(jwtSigningKey.getBytes());

    }
}