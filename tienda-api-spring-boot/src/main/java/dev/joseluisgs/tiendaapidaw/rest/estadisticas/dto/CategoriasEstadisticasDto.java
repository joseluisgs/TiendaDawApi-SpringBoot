package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.util.List;

public record CategoriasEstadisticasDto(
        List<Fila> categorias
) {
    /** Fila por categoría. */
    public record Fila(String nombre, int unidades, double recaudacion, double porcentaje) {
    }
}
