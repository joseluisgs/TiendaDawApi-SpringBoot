package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.util.List;

/**
 * T50 — ranking de clientes por gasto en la ventana.
 *
 * @param clientes filas ordenadas de mayor a menor gasto
 */
public record ClientesEstadisticasDto(
        List<Fila> clientes
) {
    /** Fila del ranking: se agrupa por email del cliente embebido en el pedido. */
    public record Fila(int pos, String nombre, String email, int pedidos, double gasto) {
    }
}
