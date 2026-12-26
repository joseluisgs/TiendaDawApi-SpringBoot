package dev.joseluisgs.tiendaapidaw.config.cassandra;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.Row;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.PreciosEstadisticasDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * T49 + T50 — acceso a Cassandra (histórico de precios y feed de actividad).
 * <p>
 * La sesión se crea <b>bajo demanda</b> (nunca al arrancar) y con reintentos espaciados,
 * para que la API funcione aunque Cassandra esté caída — mismo criterio de "modo
 * degradado" que los proyectos .NET. Todas las operaciones de escritura tragan el
 * error y solo avisan por log: el catálogo no depende de Cassandra.
 * <p>
 * OJO: las propiedades de conexión son {@code spring.cassandra.*} (D51).
 */
@Service
@Slf4j
public class CassandraHistorialService {

    /** Si Cassandra no está, no se vuelve a intentar hasta pasado este tiempo. */
    private static final long ESPERA_REINTENTO_MS = 30_000;
    private static final int TIMEOUT_SONDA_MS = 1000;

    private final Environment environment;

    private volatile CqlSession sesion;
    private volatile long ultimoIntentoMs;

    public CassandraHistorialService(Environment environment) {
        this.environment = environment;
    }

    // ------------------------------------------------------------------ sesión

    /** Sesión con el keyspace, o vacío si Cassandra no está disponible. */
    public Optional<CqlSession> sesionDisponible() {
        CqlSession actual = this.sesion;
        if (actual != null && !actual.isClosed()) {
            return Optional.of(actual);
        }
        if (System.currentTimeMillis() - ultimoIntentoMs < ESPERA_REINTENTO_MS) {
            return Optional.empty();
        }
        synchronized (this) {
            if (sesion != null && !sesion.isClosed()) {
                return Optional.of(sesion);
            }
            ultimoIntentoMs = System.currentTimeMillis();
            try {
                CqlSession nueva = crearSesion();
                this.sesion = nueva;
                log.info("Sesión de Cassandra conectada (keyspace '{}')", keyspace());
                return Optional.of(nueva);
            } catch (Exception e) {
                log.warn("Cassandra no disponible, la API sigue sin histórico: {}", e.getMessage());
                return Optional.empty();
            }
        }
    }

    private CqlSession crearSesion() {
        String hosts = environment.getProperty("spring.cassandra.contact-points", "localhost");
        int puerto = environment.getProperty("spring.cassandra.port", Integer.class, 9042);
        String datacenter = environment.getProperty("spring.cassandra.local-datacenter", "datacenter1");

        if (!alcancable(hosts.split(",")[0].trim(), puerto)) {
            throw new IllegalStateException("nadie escucha en " + hosts + ":" + puerto);
        }
        return CqlSession.builder()
                .addContactPoint(new InetSocketAddress(hosts.split(",")[0].trim(), puerto))
                .withLocalDatacenter(datacenter)
                .withKeyspace(keyspace())
                .build();
    }

    private String keyspace() {
        return environment.getProperty("spring.cassandra.keyspace-name", "tienda");
    }

    private boolean alcancable(String host, int puerto) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, puerto), TIMEOUT_SONDA_MS);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ escrituras (T49)

    /**
     * Registra un punto de precio. Si Cassandra no está, solo se avisa por log:
     * el catálogo tiene que seguir funcionando.
     */
    public void registrarPrecio(long productoId, double precio) {
        sesionDisponible().ifPresent(sesion -> {
            try {
                Instant ahora = Instant.now();
                sesion.execute("INSERT INTO historial_precios_por_producto (producto_id, fecha, precio) "
                        + "VALUES (?, ?, ?)", productoId, ahora, precio);
                // Bucket por día para la vista "qué cambió hoy"
                LocalDate dia = ahora.atZone(ZoneOffset.UTC).toLocalDate();
                sesion.execute("INSERT INTO cambios_precio_por_fecha (fecha, producto_id, precio) "
                        + "VALUES (?, ?, ?)", dia, productoId, precio);
            } catch (Exception e) {
                log.warn("No se pudo guardar el precio en Cassandra: {}", e.getMessage());
            }
        });
    }

    /**
     * Feed de actividad: último producto visto por usuario (con TTL de 180 días
     * declarado en la tabla, sin jobs de purga).
     */
    public void registrarVista(long usuarioId, long productoId, String nombreProducto) {
        sesionDisponible().ifPresent(sesion -> {
            try {
                sesion.execute("INSERT INTO vistas_por_usuario (usuario_id, fecha, producto_id, nombre) "
                        + "VALUES (?, ?, ?, ?)", usuarioId, Instant.now(), productoId, nombreProducto);
            } catch (Exception e) {
                log.warn("No se pudo guardar la vista en Cassandra: {}", e.getMessage());
            }
        });
    }

    // ------------------------------------------------------------------ lecturas (T50)

    /**
     * Histórico de precios en una ventana, del más reciente al más antiguo.
     *
     * @return vacío si no hay Cassandra (el endpoint lo traduce en 503)
     */
    public Optional<List<PreciosEstadisticasDto.Punto>> historialPrecios(
            long productoId, Instant desde, Instant hasta) {
        Optional<CqlSession> conexion = sesionDisponible();
        if (conexion.isEmpty()) {
            return Optional.empty();
        }
        try {
            List<PreciosEstadisticasDto.Punto> puntos = new ArrayList<>();
            var resultado = conexion.get().execute(
                    "SELECT fecha, precio FROM historial_precios_por_producto "
                            + "WHERE producto_id = ? AND fecha >= ? AND fecha <= ?",
                    productoId, desde, hasta);
            for (Row fila : resultado) {
                puntos.add(new PreciosEstadisticasDto.Punto(
                        fila.getInstant("fecha"), fila.getDouble("precio")));
            }
            return Optional.of(puntos);
        } catch (Exception e) {
            log.warn("No se pudo leer el histórico de Cassandra: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** ¿Está Cassandra escuchando? Lo usa el automation para decidir si salta un test. */
    public boolean disponible() {
        String hosts = environment.getProperty("spring.cassandra.contact-points", "localhost");
        int puerto = environment.getProperty("spring.cassandra.port", Integer.class, 9042);
        return alcancable(hosts.split(",")[0].trim(), puerto);
    }
}
