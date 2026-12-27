package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.util.List;

public record VentasSerieDto(
        String agrupar,
        List<Punto> series,
        Totales totales
) {
    /** Un punto de la serie: periodo (2026-12-26, 2026-W52 o 2026-12) y sus cifras. */
    public record Punto(String periodo, int pedidos, double recaudacion) {
    }

    /** Totales de la ventana, deben cuadrar con la suma de la serie. */
    public record Totales(int pedidos, double recaudacion) {
    }
}
