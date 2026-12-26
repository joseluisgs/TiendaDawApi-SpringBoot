package dev.joseluisgs.tiendaapidaw.config.errors;

import dev.joseluisgs.tiendaapidaw.rest.categorias.dto.CategoriaRequest;
import dev.joseluisgs.tiendaapidaw.rest.categorias.exceptions.CategoriaConflict;
import dev.joseluisgs.tiendaapidaw.rest.categorias.services.CategoriasService;
import dev.joseluisgs.tiendaapidaw.rest.productos.exceptions.ProductoNotFound;
import dev.joseluisgs.tiendaapidaw.rest.productos.services.ProductosService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T29 — contrato único de errores: todo sale en {@code application/problem+json} (RFC 9457)
 * con {@code type}, {@code title}, {@code status} y {@code detail}, y la validación de campos
 * añade el mapa {@code errors} (campo → mensaje).
 * <p>
 * Antes: 4 handlers duplicados por controller y el resto de excepciones al formato por defecto
 * de Boot, con estados malos (un duplicado devolvía 404 en vez de 409).
 */
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "admin", password = "admin", roles = {"ADMIN", "USER"})
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductosService productosService;

    @MockitoBean
    private CategoriasService categoriasService;

    @Test
    @DisplayName("404: producto inexistente sale como ProblemDetail")
    void productoInexistente_devuelveProblemDetail404() throws Exception {
        when(productosService.findById(anyLong())).thenThrow(new ProductoNotFound(999L));

        mockMvc.perform(get("/v1/productos/999"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.type").isNotEmpty())
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test
    @DisplayName("409: nombre duplicado devuelve Conflict (antes salía 404)")
    void categoriaDuplicada_devuelveConflict409() throws Exception {
        when(categoriasService.save(any(CategoriaRequest.class)))
                .thenThrow(new CategoriaConflict("Ya existe una categoria con el nombre TEST"));

        mockMvc.perform(post("/v1/categorias")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"TEST\",\"isDeleted\":false}"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict"));
    }

    @Test
    @DisplayName("400: la validación de campos añade el mapa errors campo → mensaje")
    void validacion_devuelve400ConMapaDeErrores() throws Exception {
        mockMvc.perform(post("/v1/categorias")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"TE\",\"isDeleted\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors.nombre").isNotEmpty());
    }

    @Test
    @DisplayName("404: una ruta inexistente también sale en ProblemDetail")
    void rutaInexistente_devuelve404EnProblemDetail() throws Exception {
        mockMvc.perform(get("/v1/esto-no-existe"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }
}
