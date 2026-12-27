package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.util.List;

public record ProductosMasVendidosDto(
        String orden,
        List<Fila> productos
) {
    /** Fila del ranking. */
    public record Fila(
            int pos,
            Long productoId,
            String nombre,
            int unidades,
            double recaudacion,
            double porcentaje
    ) {
    }
}
