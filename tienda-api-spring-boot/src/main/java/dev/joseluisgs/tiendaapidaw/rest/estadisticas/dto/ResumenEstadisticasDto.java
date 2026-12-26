package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.time.LocalDate;

/**
 * T50 — resumen general de la tienda para una ventana de fechas.
 *
 * @param periodo ventana efectivamente consultada
 * @param ventas  agregados de pedidos de la ventana
 * @param productos total de productos del catálogo (foto actual)
 * @param categorias total de categorías (foto actual)
 * @param usuarios   total de usuarios (foto actual)
 */
public record ResumenEstadisticasDto(
        Periodo periodo,
        Ventas ventas,
        long productos,
        long categorias,
        long usuarios
) {
    /** Ventana consultada: si no se pasa nada, desde el principio hasta hoy. */
    public record Periodo(LocalDate desde, LocalDate hasta, long dias) {
    }

    /** Agregados de pedidos dentro de la ventana. */
    public record Ventas(int pedidos, double recaudacion, double ticketMedio) {
    }
}
