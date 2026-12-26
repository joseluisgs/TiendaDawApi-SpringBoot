package dev.joseluisgs.tiendaapidaw.rest.estadisticas.controllers;


import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.InventarioDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ProductosMasVendidosDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ResumenEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.VentasSerieDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.services.EstadisticasService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T50 + T52 — el contrato de {@code /v1/estadisticas}: solo ADMIN, en JSON y con
 * los errores traducidos (401/403/404/503 en ProblemDetail, T29).
 */
@SpringBootTest
@AutoConfigureMockMvc
class EstadisticasRestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EstadisticasService estadisticasService;

    @Test
    @DisplayName("Sin token → 401 con ProblemDetail")
    void sinToken_devuelve401() throws Exception {
        mockMvc.perform(get("/v1/estadisticas/resumen"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @DisplayName("Rol USER → 403 con ProblemDetail (cifras de negocio)")
    @WithMockUser(username = "pepe", password = "pepe", roles = {"USER"})
    void rolUser_devuelve403() throws Exception {
        mockMvc.perform(get("/v1/estadisticas/resumen"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("ADMIN → 200 con el shape del resumen")
    @WithMockUser(username = "admin", password = "admin", roles = {"ADMIN"})
    void admin_devuelve200() throws Exception {
        when(estadisticasService.resumen(null, null)).thenReturn(new ResumenEstadisticasDto(
                new ResumenEstadisticasDto.Periodo(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), 365),
                new ResumenEstadisticasDto.Ventas(3, 300.0, 100.0),
                5, 3, 4));

        mockMvc.perform(get("/v1/estadisticas/resumen"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ventas.pedidos").value(3))
                .andExpect(jsonPath("$.ventas.recaudacion").value(300.0))
                .andExpect(jsonPath("$.productos").value(5))
                .andExpect(jsonPath("$.periodo.dias").value(365));
    }

    @Test
    @DisplayName("Los parámetros de fecha llegan convertidos a LocalDate")
    @WithMockUser(username = "admin", password = "admin", roles = {"ADMIN"})
    void fechasSeConvieren() throws Exception {
        when(estadisticasService.resumen(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)))
                .thenReturn(new ResumenEstadisticasDto(
                        new ResumenEstadisticasDto.Periodo(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30), 181),
                        new ResumenEstadisticasDto.Ventas(0, 0.0, 0.0),
                        0, 0, 0));

        mockMvc.perform(get("/v1/estadisticas/resumen?desde=2026-01-01&hasta=2026-06-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periodo.dias").value(181));
    }

    @Test
    @DisplayName("Histórico de precios con Cassandra caída → 503 ProblemDetail")
    @WithMockUser(username = "admin", password = "admin", roles = {"ADMIN"})
    void precios_sinCassandra_devuelve503() throws Exception {
        when(estadisticasService.precios(eq(1L),
                        any(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Cassandra no esta disponible: sin historial de precios"));

        mockMvc.perform(get("/v1/estadisticas/precios?productoId=1"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    @DisplayName("Histórico de precios sin productoId → 400")
    @WithMockUser(username = "admin", password = "admin", roles = {"ADMIN"})
    void precios_sinProducto_devuelve400() throws Exception {
        mockMvc.perform(get("/v1/estadisticas/precios"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Serie de ventas con agrupación válida → 200")
    @WithMockUser(username = "admin", password = "admin", roles = {"ADMIN"})
    void ventas_devuelve200() throws Exception {
        when(estadisticasService.ventas(null, null, "dia")).thenReturn(
                new VentasSerieDto("dia", List.of(), new VentasSerieDto.Totales(0, 0.0)));

        mockMvc.perform(get("/v1/estadisticas/ventas?agrupar=dia"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agrupar").value("dia"));
    }

    @Test
    @DisplayName("Inventario con el umbral por defecto → 200")
    @WithMockUser(username = "admin", password = "admin", roles = {"ADMIN"})
    void inventario_devuelve200() throws Exception {
        when(estadisticasService.inventario(5))
                .thenReturn(new InventarioDto(5, 3, 300.0, 1, 1));

        mockMvc.perform(get("/v1/estadisticas/inventario"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockMax").value(5))
                .andExpect(jsonPath("$.agotados").value(1));
    }

    @Test
    @DisplayName("Productos más vendidos → 200 con el ranking")
    @WithMockUser(username = "admin", password = "admin", roles = {"ADMIN"})
    void ranking_devuelve200() throws Exception {
        when(estadisticasService.productosMasVendidos(null, null, "unidades", 10))
                .thenReturn(new ProductosMasVendidosDto("unidades", List.of()));

        mockMvc.perform(get("/v1/estadisticas/productos-mas-vendidos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orden").value("unidades"));
    }
}

