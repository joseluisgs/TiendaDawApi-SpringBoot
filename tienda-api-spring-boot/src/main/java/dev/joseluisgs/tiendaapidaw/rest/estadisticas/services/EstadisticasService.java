package dev.joseluisgs.tiendaapidaw.rest.estadisticas.services;

import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.CategoriasEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ClientesEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.InventarioDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.PreciosEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ProductosMasVendidosDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ResumenEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.VentasSerieDto;

import java.time.LocalDate;

/**
 * T50 — cálculo de las vistas de estadísticas.
 * <p>
 * Todo se calcula al vuelo sobre los datos existentes: no hay tablas de agregados
 * ni trabajos de fondo, y las cifras nunca se afirman como absolutas (los datos
 * se acumulan entre corridas).
 */
public interface EstadisticasService {

    /** Resumen general: ventas de la ventana + foto del catálogo y de los usuarios. */
    ResumenEstadisticasDto resumen(LocalDate desde, LocalDate hasta);

    /** Serie de ventas con los periodos vacíos rellenos a cero. */
    VentasSerieDto ventas(LocalDate desde, LocalDate hasta, String agrupar);

    /** Ranking de productos vendidos por unidades o por recaudación. */
    ProductosMasVendidosDto productosMasVendidos(LocalDate desde, LocalDate hasta, String orden, int top);

    /** Desglose por categoría (las que no venden salen con ceros). */
    CategoriasEstadisticasDto categorias(LocalDate desde, LocalDate hasta);

    /** Foto del inventario actual: valor, agotados y poco stock. */
    InventarioDto inventario(int stockMax);

    /** Ranking de clientes por gasto en la ventana. */
    ClientesEstadisticasDto clientes(LocalDate desde, LocalDate hasta, int top);

    /** Histórico de precios de un producto desde Cassandra. */
    PreciosEstadisticasDto precios(Long productoId, LocalDate desde, LocalDate hasta);
}
