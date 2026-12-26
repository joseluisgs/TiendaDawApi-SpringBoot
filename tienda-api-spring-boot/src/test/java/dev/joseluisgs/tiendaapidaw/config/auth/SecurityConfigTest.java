package dev.joseluisgs.tiendaapidaw.config.auth;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Base64;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T22 + T23 + T25 + T26 + T28 — la API no es de acceso libre y los errores salen en JSON.
 * <p>
 * Antes: {@code permitAll} sobre /v1/**, {@code csrf.disable()} global y un 403 vacío sin cuerpo.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityConfigTest {

    private static final String OTRO_SECRETO = "secreto-diferente-atacante";

    @Autowired
    private MockMvc mockMvc;

    // ---------------------------------------------------------------- T22

    @Test
    @DisplayName("El catálogo sigue siendo público: GET /v1/productos sin token")
    void getProductos_sinToken_esPublico() throws Exception {
        mockMvc.perform(get("/v1/productos"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Escribir en la API sin token -> 401 con ProblemDetail (T25)")
    void postProductos_sinToken_devuelve401() throws Exception {
        mockMvc.perform(post("/v1/productos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"marca\":\"X\",\"modelo\":\"Y\",\"descripcion\":\"Z\","
                                + "\"precio\":1.0,\"categoria\":\"TEST\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test
    @DisplayName("GET /v1/categorias sin token -> 401 (exige rol USER)")
    void getCategorias_sinToken_devuelve401() throws Exception {
        mockMvc.perform(get("/v1/categorias"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Autenticado pero sin rol: DELETE /v1/users/{id} como USER -> 403 con ProblemDetail (T25)")
    @WithMockUser(username = "pepe", password = "pepe", roles = {"USER"})
    void deleteUsers_comoUser_devuelve403() throws Exception {
        mockMvc.perform(delete("/v1/users/1"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("GraphQL deja de ser público: /graphql sin token -> 401")
    void graphql_sinToken_devuelve401() throws Exception {
        mockMvc.perform(post("/graphql")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"{ __typename }\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Las imágenes del storage se siguen sirviendo sin token")
    void storage_sinToken_noEsProhibido() throws Exception {
        int status = mockMvc.perform(get("/v1/storage/no-existe.txt"))
                .andReturn().getResponse().getStatus();
        assertFalse(status == 401 || status == 403,
                "GET /v1/storage/** tiene que seguir siendo público, ha devuelto " + status);
    }

    @Test
    @DisplayName("Un token FIRMADO CON OTRO SECRETO se rechaza con 401 (T20 + T22)")
    void peticionConTokenForjado_devuelve401() throws Exception {
        String forjado = JWT.create()
                .withSubject("admin")
                .withIssuedAt(new Date())
                .withExpiresAt(new Date(System.currentTimeMillis() + 3_600_000))
                .sign(Algorithm.HMAC512(Base64.getEncoder().encode(OTRO_SECRETO.getBytes())));

        mockMvc.perform(get("/v1/categorias").header("Authorization", "Bearer " + forjado))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- T26

    @Test
    @DisplayName("/actuator/health/liveness está abierto sin token (base del automation)")
    void health_abiertoSinToken() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("/actuator/env y demás siguen cerrados")
    void actuatorPrivado_cerradoSinToken() throws Exception {
        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- T28

    @Test
    @DisplayName("GraphiQL está disponible en dev (en prod está deshabilitado)")
    void graphiql_disponibleEnDev() throws Exception {
        int status = mockMvc.perform(get("/graphiql")).andReturn().getResponse().getStatus();
        assertTrue(status >= 200 && status < 400,
                "GraphiQL tiene que estar disponible en dev, ha devuelto " + status);
    }

    // ---------------------------------------------------------------- T23

    @Test
    @DisplayName("La web de login lleva token CSRF en el formulario")
    void login_web_llevaTokenCsrf() throws Exception {
        String body = mockMvc.perform(get("/productos/login"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(body.contains("_csrf"), "El formulario de login no incluye el token CSRF");
    }

    @Test
    @DisplayName("Un POST a la web SIN token CSRF se rechaza")
    void postWeb_sinCsrf_prohibido() throws Exception {
        int status = mockMvc.perform(post("/productos/create")
                        .param("marca", "X")
                        .param("modelo", "Y")
                        .param("descripcion", "Z")
                        .param("precio", "1.0")
                        .param("categoria", "TEST"))
                .andReturn().getResponse().getStatus();

        assertTrue(status == 401 || status == 403,
                "Un POST sin CSRF tiene que ser rechazado, ha devuelto " + status);
    }
}
