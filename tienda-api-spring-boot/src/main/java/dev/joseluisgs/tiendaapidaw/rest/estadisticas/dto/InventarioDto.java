package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

/**
 * T50 — foto del inventario actual (no depende de la ventana temporal).
 *
 * @param stockMax umbral de "stock bajo" usado en el cálculo
 * @param total    número de productos vivos del catálogo
 * @param valor    valor total del stock a precio de venta
 * @param agotados productos con stock 0
 * @param bajoStock productos con stock positivo pero ≤ umbral
 */
public record InventarioDto(
        int stockMax,
        long total,
        double valor,
        int agotados,
        int bajoStock
) {
}
