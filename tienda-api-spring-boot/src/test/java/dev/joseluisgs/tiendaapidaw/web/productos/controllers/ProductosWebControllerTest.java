package dev.joseluisgs.tiendaapidaw.web.productos.controllers;

import dev.joseluisgs.tiendaapidaw.rest.categorias.models.Categoria;
import dev.joseluisgs.tiendaapidaw.rest.categorias.services.CategoriasService;
import dev.joseluisgs.tiendaapidaw.rest.productos.dto.ProductoCreateRequest;
import dev.joseluisgs.tiendaapidaw.rest.productos.dto.ProductoResponse;
import dev.joseluisgs.tiendaapidaw.rest.productos.dto.ProductoUpdateRequest;
import dev.joseluisgs.tiendaapidaw.rest.productos.services.ProductosService;
import dev.joseluisgs.tiendaapidaw.web.productos.store.UserStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageImpl;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests de la web Thymeleaf de productos: login por sesion, catalogo paginado
 * y el CRUD de las paginas HTML. La API REST tiene sus propios tests; aqui se
 * cubre la capa web (vistas, modelo y control de sesion).
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProductosWebControllerTest {

    private static final String LOGIN_URL = "/productos/login";
    private static final String CATALOGO_URL = "/productos";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductosService productosService;

    @MockitoBean
    private CategoriasService categoriasService;

    private final ProductoResponse producto = ProductoResponse.builder()
            .id(1L)
            .marca("Babolat")
            .modelo("Aero 98")
            .descripcion("Raqueta de tenis")
            .precio(120.0)
            .imagen("https://via.placeholder.com/150")
            .categoria("DEPORTES")
            .stock(5)
            .isDeleted(false)
            .build();

    /**
     * Sesion de usuario ya logueada, como la dejaria el POST de login.
     */
    private UserStore sesionLogueada() {
        UserStore store = new UserStore();
        store.setLogged(true);
        store.setLastLogin(new Date());
        return store;
    }

    private void stubCatalogo() {
        when(productosService.findAll(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(producto)));
    }

    private void stubCategorias() {
        Categoria categoria = new Categoria(UUID.randomUUID(), "DEPORTES",
                LocalDateTime.now(), LocalDateTime.now(), false);
        when(categoriasService.findAll(any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(categoria)));
    }

    // ------------------------------------------------------------------
    // Login y sesion
    // ------------------------------------------------------------------

    @Test
    void loginGetSinSesionMuestraElFormulario() throws Exception {
        mockMvc.perform(get(LOGIN_URL))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/login"));
    }

    @Test
    void loginGetConSesionActivaRedirigeAlCatalogo() throws Exception {
        mockMvc.perform(get(LOGIN_URL).sessionAttr("userSession", sesionLogueada()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(CATALOGO_URL));
    }

    @Test
    void loginPostCorrectoCreaSesionDeTreintaMinutos() throws Exception {
        MvcResult result = mockMvc.perform(post(CATALOGO_URL)
                        .param("password", "pass")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(CATALOGO_URL))
                .andReturn();

        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session, "El login debe crear la sesion");
        assertEquals(1800, session.getMaxInactiveInterval(), "La sesion caduca a los 30 minutos");
        assertNotNull(session.getAttribute("userSession"), "La sesion debe guardar el usuario");
    }

    @Test
    void loginPostIncorrectoVuelveAlFormulario() throws Exception {
        mockMvc.perform(post(CATALOGO_URL)
                        .param("password", "incorrecta")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/login"));
    }

    @Test
    void flujoDeLoginPostLuegoCatalogoCuentaLasVisitas() throws Exception {
        MvcResult login = mockMvc.perform(post(CATALOGO_URL)
                        .param("password", "pass")
                        .with(csrf()))
                .andExpect(redirectedUrl(CATALOGO_URL))
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        assertNotNull(session);

        stubCatalogo();
        mockMvc.perform(get(CATALOGO_URL)
                        .session(session)
                        .header("Accept-Language", "es-ES"))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/index"))
                .andExpect(model().attributeExists("productosPage", "search", "welcomeMessage",
                        "numVisitas", "lastLoginDate"))
                .andExpect(model().attribute("numVisitas", 1));
    }

    @Test
    void logoutInvalidaLaSesion() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userSession", sesionLogueada());

        mockMvc.perform(get("/productos/logout").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(CATALOGO_URL));

        // Tras invalidarse, cualquier acceso a la sesion debe fallar
        assertThrows(IllegalStateException.class, () -> session.getAttribute("userSession"));
    }

    // ------------------------------------------------------------------
    // Catalogo (index)
    // ------------------------------------------------------------------

    @Test
    void indexSinSesionRedirigeAlLogin() throws Exception {
        mockMvc.perform(get(CATALOGO_URL))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));
    }

    @Test
    void indexConSesionOrdenadoDescendenteConBusqueda() throws Exception {
        stubCatalogo();

        mockMvc.perform(get(CATALOGO_URL)
                        .sessionAttr("userSession", sesionLogueada())
                        .param("search", "babolat")
                        .param("page", "0")
                        .param("size", "10")
                        .param("sortBy", "precio")
                        .param("direction", "desc")
                        .header("Accept-Language", "es-ES"))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/index"))
                .andExpect(model().attributeExists("productosPage", "welcomeMessage",
                        "numVisitas", "lastLoginDate"))
                .andExpect(model().attribute("search", "babolat"))
                .andExpect(model().attribute("numVisitas", 1));
    }

    @Test
    void indexConSesionOrdenadoAscendenteSinBusqueda() throws Exception {
        stubCatalogo();

        mockMvc.perform(get("/productos/list")
                        .sessionAttr("userSession", sesionLogueada())
                        .param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/index"))
                .andExpect(model().attribute("search", ""));
    }

    // ------------------------------------------------------------------
    // Detalles
    // ------------------------------------------------------------------

    @Test
    void detailsSinSesionRedirigeAlLogin() throws Exception {
        mockMvc.perform(get("/productos/details/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));
    }

    @Test
    void detailsConSesionMuestraElProducto() throws Exception {
        when(productosService.findById(1L)).thenReturn(producto);

        mockMvc.perform(get("/productos/details/1")
                        .sessionAttr("userSession", sesionLogueada()))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/details"))
                .andExpect(model().attribute("producto", producto));
    }

    // ------------------------------------------------------------------
    // Crear
    // ------------------------------------------------------------------

    @Test
    void createFormSinSesionRedirigeAlLogin() throws Exception {
        mockMvc.perform(get("/productos/create"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));
    }

    @Test
    void createFormConSesionMuestraElFormularioConCategorias() throws Exception {
        stubCategorias();

        mockMvc.perform(get("/productos/create")
                        .sessionAttr("userSession", sesionLogueada()))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/create"))
                .andExpect(model().attributeExists("producto", "categorias"));
    }

    @Test
    void createSinSesionRedirigeAlLoginYNoGuardaNada() throws Exception {
        mockMvc.perform(post("/productos/create")
                        .with(csrf())
                        .param("marca", "Babolat")
                        .param("modelo", "Aero 98")
                        .param("precio", "120.0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));

        verify(productosService, never()).save(any(ProductoCreateRequest.class));
    }

    @Test
    void createConErroresDeValidacionVuelveAlFormulario() throws Exception {
        stubCategorias();

        mockMvc.perform(post("/productos/create")
                        .with(csrf())
                        .sessionAttr("userSession", sesionLogueada())
                        .param("marca", "")
                        .param("modelo", "Aero 98"))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/create"))
                .andExpect(model().attributeExists("categorias"))
                .andExpect(model().attributeHasErrors("producto"));
    }

    @Test
    void createValidoGuardaYRedirigeAlCatalogo() throws Exception {
        when(productosService.save(any(ProductoCreateRequest.class))).thenReturn(producto);

        mockMvc.perform(post("/productos/create")
                        .with(csrf())
                        .sessionAttr("userSession", sesionLogueada())
                        .param("marca", "Babolat")
                        .param("modelo", "Aero 98")
                        .param("descripcion", "Raqueta de tenis")
                        .param("precio", "120.0")
                        .param("categoria", "DEPORTES")
                        .param("stock", "5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(CATALOGO_URL));

        verify(productosService).save(any(ProductoCreateRequest.class));
    }

    // ------------------------------------------------------------------
    // Actualizar
    // ------------------------------------------------------------------

    @Test
    void updateFormSinSesionRedirigeAlLogin() throws Exception {
        mockMvc.perform(get("/productos/update/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));
    }

    @Test
    void updateFormConSesionRellenaElFormulario() throws Exception {
        stubCategorias();
        when(productosService.findById(1L)).thenReturn(producto);

        mockMvc.perform(get("/productos/update/1")
                        .sessionAttr("userSession", sesionLogueada()))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/update"))
                .andExpect(model().attributeExists("producto", "categorias"));
    }

    @Test
    void updateSinSesionRedirigeAlLoginYNoActualizaNada() throws Exception {
        mockMvc.perform(post("/productos/update/1")
                        .with(csrf())
                        .param("marca", "Babolat")
                        .param("modelo", "Aero 98"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));

        verify(productosService, never()).update(anyLong(), any(ProductoUpdateRequest.class));
    }

    @Test
    void updateConErroresDeValidacionVuelveAlFormulario() throws Exception {
        stubCategorias();

        mockMvc.perform(post("/productos/update/1")
                        .with(csrf())
                        .sessionAttr("userSession", sesionLogueada())
                        .param("marca", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/update"))
                .andExpect(model().attributeHasErrors("producto"));
    }

    @Test
    void updateValidoActualizaYRedirigeAlCatalogo() throws Exception {
        when(productosService.update(anyLong(), any(ProductoUpdateRequest.class)))
                .thenReturn(producto);

        mockMvc.perform(post("/productos/update/1")
                        .with(csrf())
                        .sessionAttr("userSession", sesionLogueada())
                        .param("marca", "Babolat")
                        .param("modelo", "Aero 98")
                        .param("descripcion", "Raqueta de tenis")
                        .param("precio", "120.0")
                        .param("categoria", "DEPORTES")
                        .param("stock", "5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(CATALOGO_URL));

        verify(productosService).update(anyLong(), any(ProductoUpdateRequest.class));
    }

    // ------------------------------------------------------------------
    // Borrar
    // ------------------------------------------------------------------

    @Test
    void deleteSinSesionRedirigeAlLogin() throws Exception {
        mockMvc.perform(post("/productos/delete/1").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));
    }

    @Test
    void deleteConSesionEliminaYRedirigeAlCatalogo() throws Exception {
        mockMvc.perform(post("/productos/delete/1")
                        .with(csrf())
                        .sessionAttr("userSession", sesionLogueada()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(CATALOGO_URL));

        verify(productosService).deleteById(1L);
    }

    // ------------------------------------------------------------------
    // Imagen
    // ------------------------------------------------------------------

    @Test
    void updateImageFormSinSesionRedirigeAlLogin() throws Exception {
        mockMvc.perform(get("/productos/update-image/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));
    }

    @Test
    void updateImageFormConSesionMuestraElFormulario() throws Exception {
        when(productosService.findById(1L)).thenReturn(producto);

        mockMvc.perform(get("/productos/update-image/1")
                        .sessionAttr("userSession", sesionLogueada()))
                .andExpect(status().isOk())
                .andExpect(view().name("productos/update-image"))
                .andExpect(model().attribute("producto", producto));
    }

    @Test
    void updateImageSinSesionRedirigeAlLogin() throws Exception {
        MockMultipartFile imagen = new MockMultipartFile(
                "imagen", "foto.jpg", "image/jpeg", "contenido".getBytes());

        mockMvc.perform(multipart("/productos/update-image/1")
                        .file(imagen)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(LOGIN_URL));
    }

    @Test
    void updateImageConSesionActualizaLaImagen() throws Exception {
        MockMultipartFile imagen = new MockMultipartFile(
                "imagen", "foto.jpg", "image/jpeg", "contenido".getBytes());
        when(productosService.updateImage(anyLong(), any(), anyBoolean())).thenReturn(producto);

        mockMvc.perform(multipart("/productos/update-image/1")
                        .file(imagen)
                        .with(csrf())
                        .sessionAttr("userSession", sesionLogueada()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(CATALOGO_URL));

        verify(productosService).updateImage(anyLong(), any(), eq(true));
    }
}
