package dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto;

import java.time.Instant;
import java.util.List;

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
