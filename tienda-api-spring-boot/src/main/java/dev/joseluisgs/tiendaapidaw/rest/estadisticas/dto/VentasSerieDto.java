package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.util.List;

/**
 * T50 — serie temporal de ventas con los periodos vacíos rellenos a cero,
 * para poder pintar la gráfica sin huecos.
 *
 * @param agrupar {@code dia}, {@code semana} (ISO 8601) o {@code mes}
 * @param series  una fila por periodo, en orden cronológico
 * @param totales suma de la serie (misma ventana)
 */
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
