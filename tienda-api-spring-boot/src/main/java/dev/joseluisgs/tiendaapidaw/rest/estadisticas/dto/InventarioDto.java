package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

public record InventarioDto(
        int stockMax,
        long total,
        double valor,
        int agotados,
        int bajoStock
) {
}
