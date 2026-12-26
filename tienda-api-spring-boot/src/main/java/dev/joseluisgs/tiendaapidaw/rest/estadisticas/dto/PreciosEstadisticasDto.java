package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.time.Instant;
import java.util.List;

/**
 * T50 — evolución del precio de un producto leída de <b>Cassandra</b>.
 *
 * @param productoId         producto consultado
 * @param puntos             número de puntos devueltos
 * @param minimo             precio mínimo de la ventana (null si no hay puntos)
 * @param maximo             precio máximo
 * @param media              precio medio
 * @param ultimo             último precio registrado
 * @param variacionPorcentual variación entre el primero y el último (null si hay menos de 2)
 * @param serie              puntos en orden cronológico descendente
 */
public record PreciosEstadisticasDto(
        Long productoId,
        int puntos,
        Double minimo,
        Double maximo,
        Double media,
        Double ultimo,
        Double variacionPorcentual,
        List<Punto> serie
) {
    /** Un punto del histórico: cuándo y a qué precio. */
    public record Punto(Instant fecha, double precio) {
    }
}
