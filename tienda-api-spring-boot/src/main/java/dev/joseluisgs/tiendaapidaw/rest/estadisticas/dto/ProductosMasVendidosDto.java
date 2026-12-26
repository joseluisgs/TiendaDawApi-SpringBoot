package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.util.List;

/**
 * T50 — ranking de productos vendidos.
 * <p>
 * El nombre sale de la línea del pedido (dato histórico), así que un producto
 * borrado sigue apareciendo en el ranking de su época.
 *
 * @param orden    {@code unidades} o {@code recaudacion}
 * @param productos filas ordenadas de mayor a menor
 */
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
