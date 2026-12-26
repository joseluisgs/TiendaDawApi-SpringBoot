package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.time.LocalDate;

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
