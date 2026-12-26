package dev.joseluisgs.tiendaapidaw.rest.estadisticas.controllers;

import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.CategoriasEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ClientesEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.InventarioDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.PreciosEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ProductosMasVendidosDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ResumenEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.VentasSerieDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.services.EstadisticasService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * T50 — estadísticas de la tienda (inspirado en el {@code EstadisticasController} .NET).
 * <p>
 * Son solo lectura y están reservadas al rol <b>ADMIN</b> porque incluyen cifras de
 * negocio y datos de clientes. Todas las vistas se calculan al vuelo: no hay tablas
 * de agregados ni trabajos de fondo.
 * <p>
 * Excepción: {@code /precios} lee el histórico de <b>Cassandra</b> y responde 503 si
 * el nodo no está disponible (la API sigue funcionando en modo degradado).
 */
@RestController
@RequestMapping("${api.version}/estadisticas")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Estadísticas", description = "Vistas de negocio de la tienda (solo ADMIN)")
@Slf4j
public class EstadisticasRestController {

    private final EstadisticasService estadisticasService;

    @Autowired
    public EstadisticasRestController(EstadisticasService estadisticasService) {
        this.estadisticasService = estadisticasService;
    }

    @Operation(summary = "Resumen general",
            description = "Ventas de la ventana más la foto del catálogo y de los usuarios")
    @GetMapping("/resumen")
    public ResponseEntity<ResumenEstadisticasDto> resumen(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        log.info("Calculando resumen estadístico {}..{}", desde, hasta);
        return ResponseEntity.ok(estadisticasService.resumen(desde, hasta));
    }

    @Operation(summary = "Serie de ventas",
            description = "Periodos vacíos rellenos a cero para pintar la gráfica sin huecos")
    @GetMapping("/ventas")
    public ResponseEntity<VentasSerieDto> ventas(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "mes") String agrupar) {
        log.info("Calculando serie de ventas ({})", agrupar);
        return ResponseEntity.ok(estadisticasService.ventas(desde, hasta, agrupar));
    }

    @Operation(summary = "Productos más vendidos",
            description = "Ranking por unidades o por recaudación (el nombre sale del propio pedido)")
    @GetMapping("/productos-mas-vendidos")
    public ResponseEntity<ProductosMasVendidosDto> productosMasVendidos(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "unidades") String orden,
            @RequestParam(defaultValue = "10") int top) {
        log.info("Calculando ranking de productos ({}, top {})", orden, top);
        return ResponseEntity.ok(estadisticasService.productosMasVendidos(desde, hasta, orden, top));
    }

    @Operation(summary = "Ventas por categoría",
            description = "Las categorías sin ventas salen con ceros")
    @GetMapping("/categorias")
    public ResponseEntity<CategoriasEstadisticasDto> categorias(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        log.info("Calculando estadísticas por categoría");
        return ResponseEntity.ok(estadisticasService.categorias(desde, hasta));
    }

    @Operation(summary = "Inventario", description = "Foto actual: valor del stock, agotados y poco stock")
    @GetMapping("/inventario")
    public ResponseEntity<InventarioDto> inventario(
            @Parameter(description = "Umbral de stock bajo") @RequestParam(defaultValue = "5") int stockMax) {
        log.info("Calculando inventario (umbral {})", stockMax);
        return ResponseEntity.ok(estadisticasService.inventario(stockMax));
    }

    @Operation(summary = "Clientes", description = "Ranking de clientes por gasto en la ventana")
    @GetMapping("/clientes")
    public ResponseEntity<ClientesEstadisticasDto> clientes(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "10") int top) {
        log.info("Calculando ranking de clientes (top {})", top);
        return ResponseEntity.ok(estadisticasService.clientes(desde, hasta, top));
    }

    @Operation(summary = "Histórico de precios",
            description = "Serie de precios desde Cassandra; 503 si el nodo no está disponible")
    @GetMapping("/precios")
    public ResponseEntity<PreciosEstadisticasDto> precios(
            @Parameter(description = "Id del producto") @RequestParam Long productoId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        log.info("Calculando histórico de precios del producto {}", productoId);
        return ResponseEntity.ok(estadisticasService.precios(productoId, desde, hasta));
    }
}
