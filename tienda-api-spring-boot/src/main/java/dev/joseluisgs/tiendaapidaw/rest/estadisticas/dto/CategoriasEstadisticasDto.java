package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.util.List;

/**
 * T50 — desglose de ventas por categoría.
 * <p>
 * Las categorías sin ventas aparecen con ceros, para que la gráfica muestre el
 * catálogo completo.
 *
 * @param categorias una fila por categoría
 */
public record CategoriasEstadisticasDto(
        List<Fila> categorias
) {
    /** Fila por categoría. */
    public record Fila(String nombre, int unidades, double recaudacion, double porcentaje) {
    }
}
