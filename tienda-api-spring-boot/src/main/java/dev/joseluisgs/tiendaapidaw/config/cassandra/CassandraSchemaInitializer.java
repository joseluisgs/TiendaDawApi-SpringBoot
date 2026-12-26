package dev.joseluisgs.tiendaapidaw.config.cassandra;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.cql.ResultSet;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * T48 — esquema de Cassandra al arrancar (keyspace + 3 tablas).
 * <p>
 * En Cassandra no hay migraciones: el esquema se declara con {@code CREATE ... IF NOT EXISTS}
 * y se puede ampliar en caliente. Mismo patrón que los proyectos .NET
 * ({@code CassandraSchemaExtensions}):
 * <ul>
 *   <li>se espera al nodo hasta 60 s (la imagen tarda ~30-60 s en estar lista);</li>
 *   <li>si sigue caído, <b>la API arranca igual</b> en modo degradado (sin histórico);</li>
 *   <li>la sesión temporal NO lleva keyspace, porque el keyspace todavía no existe.</li>
 * </ul>
 * Las escrituras/lecturas de negocio se hacen con la {@code CqlSession} de Spring, que sí
 * lleva el keyspace ({@code spring.cassandra.keyspace-name}).
 */
@Component
@Slf4j
public class CassandraSchemaInitializer implements ApplicationRunner {

    /**
     * Reintentos por defecto: en dev no tiene Cassandra casi nunca y esperar 60 s en
     * cada arranque (y en cada contexto de test) sería insoportable. En prod se sube
     * con {@code cassandra.schema.max-attempts} para esperar al contenedor.
     */
    private static final int INTENTOS_POR_DEFECTO = 3;
    private static final long ESPERA_POR_DEFECTO_MS = 1000;

    private final Environment environment;

    public CassandraSchemaInitializer(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        String keyspace = environment.getProperty("spring.cassandra.keyspace-name", "tienda");
        String hosts = environment.getProperty("spring.cassandra.contact-points", "localhost");
        int puerto = environment.getProperty("spring.cassandra.port", Integer.class, 9042);
        String datacenter = environment.getProperty("spring.cassandra.local-datacenter", "datacenter1");
        int maxIntentos = environment.getProperty("cassandra.schema.max-attempts",
                Integer.class, INTENTOS_POR_DEFECTO);
        long esperaMs = environment.getProperty("cassandra.schema.delay-ms",
                Long.class, ESPERA_POR_DEFECTO_MS);

        // Sonda rápida: si nadie escucha en el puerto, ni se intenta (el driver se
        // tarda varios segundos por intento y esto se ejecuta en CADA contexto de test)
        if (!alcancable(hosts.split(",")[0].trim(), puerto)) {
            log.warn("Cassandra no escucha en {}:{}: la API arranca en modo degradado "
                    + "(sin histórico de precios ni feed de actividad)", hosts, puerto);
            return;
        }

        for (int intento = 1; intento <= maxIntentos; intento++) {
            try (CqlSession temporal = CqlSession.builder()
                    .addContactPoint(new InetSocketAddress(hosts.split(",")[0].trim(), puerto))
                    .withLocalDatacenter(datacenter)
                    .build()) {

                temporal.execute("CREATE KEYSPACE IF NOT EXISTS " + keyspace
                        + " WITH replication = {'class': 'SimpleStrategy', 'replication_factor': 1}");

                // Q-A: histórico de precios de un producto. Partición = producto (se cambia
                // de precio unas pocas veces al año), clustering fecha DESC => los puntos
                // salen del más reciente al más antiguo sin ORDER BY.
                ejecutar(temporal, "CREATE TABLE IF NOT EXISTS " + keyspace + ".historial_precios_por_producto ("
                        + "producto_id bigint, fecha timestamp, precio double, "
                        + "PRIMARY KEY (producto_id, fecha)) WITH CLUSTERING ORDER BY (fecha DESC)");

                // Q-C: qué precios cambiaron en un día. Bucketing de serie temporal: la
                // partición es EL DÍA, no el timestamp, para acotar el crecimiento.
                ejecutar(temporal, "CREATE TABLE IF NOT EXISTS " + keyspace + ".cambios_precio_por_fecha ("
                        + "fecha date, producto_id bigint, precio double, "
                        + "PRIMARY KEY (fecha, producto_id))");

                // Q-B: feed de actividad, últimos productos vistos por usuario. El TTL
                // nativo (180 días) caduca las filas SOLO, sin jobs de purga.
                ejecutar(temporal, "CREATE TABLE IF NOT EXISTS " + keyspace + ".vistas_por_usuario ("
                        + "usuario_id bigint, fecha timestamp, producto_id bigint, nombre text, "
                        + "PRIMARY KEY (usuario_id, fecha)) "
                        + "WITH CLUSTERING ORDER BY (fecha DESC) AND default_time_to_live = 15552000");

                log.info("Esquema de Cassandra listo en el keyspace '{}'", keyspace);
                return;

            } catch (Exception e) {
                log.warn("Cassandra aun no acepta conexiones (intento {}/{}): {}",
                        intento, maxIntentos, e.getMessage());
                if (intento >= maxIntentos) {
                    break;
                }
                try {
                    Thread.sleep(esperaMs);
                } catch (InterruptedException interrumpido) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        log.warn("Cassandra no disponible tras {} intentos: la API arranca en modo degradado "
                + "(sin histórico de precios ni feed de actividad)", maxIntentos);
    }

    private void ejecutar(CqlSession session, String cql) {
        ResultSet resultado = session.execute(cql);
        if (resultado.wasApplied()) {
            log.debug("Schema OK: {}", cql.substring(0, Math.min(70, cql.length())) + "...");
        }
    }

    /** ¿Hay algo escuchando en el puerto? Falla en milisegundos si no lo hay. */
    private boolean alcancable(String host, int puerto) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, puerto), 1000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
