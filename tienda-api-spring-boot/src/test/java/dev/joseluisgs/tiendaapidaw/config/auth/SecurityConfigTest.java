package dev.joseluisgs.tiendaapidaw.config.auth;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Base64;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T22 + T23 — verifica que la API deja de ser de acceso libre y que la web tiene CSRF.
 * <p>
 * Antes: {@code permitAll} sobre /v1/** y {@code csrf.disable()} global.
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
    @DisplayName("Escribir en la API sin token está prohibido: POST /v1/productos -> 403")
    void postProductos_sinToken_prohibido() throws Exception {
        mockMvc.perform(post("/v1/productos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"marca\":\"X\",\"modelo\":\"Y\",\"descripcion\":\"Z\","
                                + "\"precio\":1.0,\"categoria\":\"TEST\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /v1/categorias sin token -> 403 (exige rol USER)")
    void getCategorias_sinToken_prohibido() throws Exception {
        mockMvc.perform(get("/v1/categorias"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GraphQL deja de ser público: /graphql sin token -> 403")
    void graphql_sinToken_prohibido() throws Exception {
        mockMvc.perform(post("/graphql")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"{ __typename }\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Las imágenes del storage se siguen sirviendo sin token")
    void storage_sinToken_noEsProhibido() throws Exception {
        int status = mockMvc.perform(get("/storage/no-existe.txt"))
                .andReturn().getResponse().getStatus();
        assertFalse(status == 401 || status == 403,
                "GET /storage/** tiene que seguir siendo público, ha devuelto " + status);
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
    @DisplayName("Un POST a la web SIN token CSRF se rechaza con 403")
    void postWeb_sinCsrf_prohibido() throws Exception {
        mockMvc.perform(post("/productos/create")
                        .param("marca", "X")
                        .param("modelo", "Y")
                        .param("descripcion", "Z")
                        .param("precio", "1.0")
                        .param("categoria", "TEST"))
                .andExpect(status().isForbidden());
    }
}
