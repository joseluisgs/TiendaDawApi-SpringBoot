package dev.joseluisgs.tiendaapidaw.rest.estadisticas.services;

import dev.joseluisgs.tiendaapidaw.config.cassandra.CassandraHistorialService;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.CategoriasEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ClientesEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.InventarioDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.PreciosEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ProductosMasVendidosDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ResumenEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.VentasSerieDto;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.models.LineaPedido;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.models.Pedido;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.repositories.PedidosRepository;
import dev.joseluisgs.tiendaapidaw.rest.productos.exceptions.ProductoNotFound;
import dev.joseluisgs.tiendaapidaw.rest.productos.models.Producto;
import dev.joseluisgs.tiendaapidaw.rest.productos.repositories.ProductosRepository;
import dev.joseluisgs.tiendaapidaw.rest.categorias.models.Categoria;
import dev.joseluisgs.tiendaapidaw.rest.categorias.repositories.CategoriasRepository;
import dev.joseluisgs.tiendaapidaw.rest.users.repositories.UsersRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * T50 — cálculo de estadísticas al vuelo.
 * <p>
 * Fuentes: pedidos (MongoDB), catálogo y usuarios (PostgreSQL) e histórico de
 * precios (Cassandra). Todo se agrega <b>en memoria</b>: es una herramienta de
 * informe, no un almacén de datos, y evita tablas de agregados y trabajos de fondo.
 */
@Service
@Slf4j
public class EstadisticasServiceImpl implements EstadisticasService {

    private static final LocalDate SIN_DESDE = LocalDate.of(1970, 1, 1);
    private static final int TOP_POR_DEFECTO = 10;
    private static final int TOP_MAXIMO = 50;

    private final PedidosRepository pedidosRepository;
    private final ProductosRepository productosRepository;
    private final CategoriasRepository categoriasRepository;
    private final UsersRepository usersRepository;
    private final CassandraHistorialService historial;

    public EstadisticasServiceImpl(PedidosRepository pedidosRepository,
                                   ProductosRepository productosRepository,
                                   CategoriasRepository categoriasRepository,
                                   UsersRepository usersRepository,
                                   CassandraHistorialService historial) {
        this.pedidosRepository = pedidosRepository;
        this.productosRepository = productosRepository;
        this.categoriasRepository = categoriasRepository;
        this.usersRepository = usersRepository;
        this.historial = historial;
    }

    // ------------------------------------------------------------------ resumen

    @Override
    public ResumenEstadisticasDto resumen(LocalDate desde, LocalDate hasta) {
        LocalDate desdeReal = desde != null ? desde : SIN_DESDE;
        LocalDate hastaReal = hasta != null ? hasta : LocalDate.now();
        List<Pedido> pedidos = enVentana(desdeReal, hastaReal);

        double recaudacion = pedidos.stream().mapToDouble(this::totalDe).sum();
        int total = pedidos.size();
        double ticketMedio = total == 0 ? 0.0 : recaudacion / total;

        return new ResumenEstadisticasDto(
                new ResumenEstadisticasDto.Periodo(desdeReal, hastaReal,
                        hastaReal.toEpochDay() - desdeReal.toEpochDay() + 1),
                new ResumenEstadisticasDto.Ventas(total, redondea(recaudacion), redondea(ticketMedio)),
                productosRepository.count(),
                categoriasRepository.count(),
                usersRepository.count());
    }

    // ------------------------------------------------------------------ serie

    @Override
    public VentasSerieDto ventas(LocalDate desde, LocalDate hasta, String agrupar) {
        String agrupacion = agrupar == null ? "mes" : agrupar.toLowerCase(Locale.ROOT);
        if (!List.of("dia", "semana", "mes").contains(agrupacion)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "agrupar tiene que ser dia, semana o mes");
        }
        LocalDate desdeReal = desde != null ? desde : SIN_DESDE;
        LocalDate hastaReal = hasta != null ? hasta : LocalDate.now();

        Map<String, double[]> acumulado = new LinkedHashMap<>(); // [pedidos, recaudacion]
        for (Pedido pedido : enVentana(desdeReal, hastaReal)) {
            String clave = clavePeriodo(pedido.getCreatedAt().toLocalDate(), agrupacion);
            double[] cifras = acumulado.computeIfAbsent(clave, k -> new double[2]);
            cifras[0]++;
            cifras[1] += totalDe(pedido);
        }

        // Rellenamos los periodos vacíos a cero para que la gráfica no tenga huecos
        List<VentasSerieDto.Punto> puntos = new ArrayList<>();
        for (LocalDate dia = desdeReal; !dia.isAfter(hastaReal); dia = siguiente(dia, agrupacion)) {
            String clave = clavePeriodo(dia, agrupacion);
            double[] cifras = acumulado.getOrDefault(clave, new double[2]);
            puntos.add(new VentasSerieDto.Punto(clave, (int) cifras[0], redondea(cifras[1])));
            acumulado.remove(clave);
        }
        // Por si el rango inicial es muy grande, no perdemos lo que haya fuera del bucle
        acumulado.forEach((clave, cifras) ->
                puntos.add(new VentasSerieDto.Punto(clave, (int) cifras[0], redondea(cifras[1]))));
        puntos.sort(Comparator.comparing(VentasSerieDto.Punto::periodo));

        int totalesPedidos = puntos.stream().mapToInt(VentasSerieDto.Punto::pedidos).sum();
        double totalesRecaudacion = puntos.stream().mapToDouble(VentasSerieDto.Punto::recaudacion).sum();
        return new VentasSerieDto(agrupacion, puntos,
                new VentasSerieDto.Totales(totalesPedidos, redondea(totalesRecaudacion)));
    }

    // ------------------------------------------------------------------ rankings

    @Override
    public ProductosMasVendidosDto productosMasVendidos(LocalDate desde, LocalDate hasta,
                                                         String orden, int top) {
        String criterio = orden == null ? "unidades" : orden.toLowerCase(Locale.ROOT);
        if (!List.of("unidades", "recaudacion").contains(criterio)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "orden tiene que ser unidades o recaudacion");
        }
        Map<Long, double[]> agregado = new LinkedHashMap<>(); // [unidades, recaudacion]
        for (Pedido pedido : enVentana(desde != null ? desde : SIN_DESDE,
                hasta != null ? hasta : LocalDate.now())) {
            for (LineaPedido linea : nullSafe(pedido)) {
                double[] cifras = agregado.computeIfAbsent(linea.getIdProducto(), k -> new double[2]);
                cifras[0] += linea.getCantidad() == null ? 0 : linea.getCantidad();
                cifras[1] += linea.getTotal() == null ? 0 : linea.getTotal();
            }
        }

        double totalRecaudacion = agregado.values().stream().mapToDouble(c -> c[1]).sum();
        List<ProductosMasVendidosDto.Fila> filas = new ArrayList<>();
        agregado.forEach((id, cifras) -> filas.add(new ProductosMasVendidosDto.Fila(
                0, id, nombreDeProducto(id),
                (int) cifras[0], redondea(cifras[1]),
                totalRecaudacion == 0 ? 0.0 : redondea(cifras[1] * 100 / totalRecaudacion))));
        filas.sort("unidades".equals(criterio)
                ? Comparator.comparingInt(ProductosMasVendidosDto.Fila::unidades).reversed()
                : Comparator.comparingDouble(ProductosMasVendidosDto.Fila::recaudacion).reversed());

        int limite = Math.min(top <= 0 ? TOP_POR_DEFECTO : Math.min(top, TOP_MAXIMO), filas.size());
        List<ProductosMasVendidosDto.Fila> topFilas = new ArrayList<>(filas.subList(0, limite));
        for (int i = 0; i < topFilas.size(); i++) {
            topFilas.set(i, new ProductosMasVendidosDto.Fila(i + 1, topFilas.get(i).productoId(),
                    topFilas.get(i).nombre(), topFilas.get(i).unidades(),
                    topFilas.get(i).recaudacion(), topFilas.get(i).porcentaje()));
        }
        return new ProductosMasVendidosDto(criterio, topFilas);
    }

    @Override
    public CategoriasEstadisticasDto categorias(LocalDate desde, LocalDate hasta) {
        // Mapa producto -> categoría para poder atribuir cada línea
        Map<Long, String> categoriaDeProducto = new LinkedHashMap<>();
        for (Producto producto : productosRepository.findAll()) {
            categoriaDeProducto.put(producto.getId(),
                    producto.getCategoria() != null ? producto.getCategoria().getNombre() : "(sin categoría)");
        }

        Map<String, double[]> porCategoria = new LinkedHashMap<>();
        for (Categoria categoria : categoriasRepository.findAll()) {
            porCategoria.computeIfAbsent(categoria.getNombre(), k -> new double[2]);
        }
        for (Pedido pedido : enVentana(desde != null ? desde : SIN_DESDE,
                hasta != null ? hasta : LocalDate.now())) {
            for (LineaPedido linea : nullSafe(pedido)) {
                String nombre = categoriaDeProducto.getOrDefault(linea.getIdProducto(), "(sin categoría)");
                double[] cifras = porCategoria.computeIfAbsent(nombre, k -> new double[2]);
                cifras[0] += linea.getCantidad() == null ? 0 : linea.getCantidad();
                cifras[1] += linea.getTotal() == null ? 0 : linea.getTotal();
            }
        }

        double total = porCategoria.values().stream().mapToDouble(c -> c[1]).sum();
        List<CategoriasEstadisticasDto.Fila> filas = porCategoria.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue()[1], a.getValue()[1]))
                .map(e -> new CategoriasEstadisticasDto.Fila(e.getKey(),
                        (int) e.getValue()[0], redondea(e.getValue()[1]),
                        total == 0 ? 0.0 : redondea(e.getValue()[1] * 100 / total)))
                .toList();
        return new CategoriasEstadisticasDto(filas);
    }

    @Override
    public InventarioDto inventario(int stockMax) {
        int umbral = Math.max(0, stockMax);
        long total = 0;
        double valor = 0.0;
        int agotados = 0;
        int bajoStock = 0;
        for (Producto producto : productosRepository.findAll()) {
            if (Boolean.TRUE.equals(producto.getIsDeleted())) {
                continue;
            }
            int stock = producto.getStock() == null ? 0 : producto.getStock();
            double precio = producto.getPrecio() == null ? 0.0 : producto.getPrecio();
            total++;
            valor += precio * stock;
            if (stock == 0) {
                agotados++;
            } else if (stock <= umbral) {
                bajoStock++;
            }
        }
        return new InventarioDto(umbral, total, redondea(valor), agotados, bajoStock);
    }

    @Override
    public ClientesEstadisticasDto clientes(LocalDate desde, LocalDate hasta, int top) {
        Map<String, double[]> porCliente = new LinkedHashMap<>(); // [pedidos, gasto]
        Map<String, String> nombres = new LinkedHashMap<>();
        for (Pedido pedido : enVentana(desde != null ? desde : SIN_DESDE,
                hasta != null ? hasta : LocalDate.now())) {
            if (pedido.getCliente() == null) {
                continue;
            }
            String clave = pedido.getCliente().email() != null
                    ? pedido.getCliente().email()
                    : pedido.getCliente().nombreCompleto();
            double[] cifras = porCliente.computeIfAbsent(clave, k -> new double[2]);
            cifras[0]++;
            cifras[1] += totalDe(pedido);
            nombres.putIfAbsent(clave, pedido.getCliente().nombreCompleto());
        }

        List<ClientesEstadisticasDto.Fila> filas = new ArrayList<>();
        porCliente.forEach((email, cifras) -> filas.add(new ClientesEstadisticasDto.Fila(
                0, nombres.getOrDefault(email, email), email,
                (int) cifras[0], redondea(cifras[1]))));
        filas.sort(Comparator.comparingDouble(ClientesEstadisticasDto.Fila::gasto).reversed());

        int limite = Math.min(top <= 0 ? TOP_POR_DEFECTO : Math.min(top, TOP_MAXIMO), filas.size());
        List<ClientesEstadisticasDto.Fila> topFilas = new ArrayList<>(filas.subList(0, limite));
        List<ClientesEstadisticasDto.Fila> resultado = new ArrayList<>();
        for (int i = 0; i < topFilas.size(); i++) {
            resultado.add(new ClientesEstadisticasDto.Fila(i + 1, topFilas.get(i).nombre(),
                    topFilas.get(i).email(), topFilas.get(i).pedidos(), topFilas.get(i).gasto()));
        }
        return new ClientesEstadisticasDto(resultado);
    }

    // ------------------------------------------------------------------ precios (Cassandra)

    @Override
    public PreciosEstadisticasDto precios(Long productoId, LocalDate desde, LocalDate hasta) {
        if (productoId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "productoId es obligatorio");
        }
        if (!productosRepository.existsById(productoId)) {
            throw new ProductoNotFound(productoId);
        }
        LocalDate desdeReal = desde != null ? desde : SIN_DESDE;
        LocalDate hastaReal = hasta != null ? hasta : LocalDate.now();
        Instant desdeInstant = desdeReal.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant hastaInstant = hastaReal.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        Optional<List<PreciosEstadisticasDto.Punto>> puntos =
                historial.historialPrecios(productoId, desdeInstant, hastaInstant);
        if (puntos.isEmpty()) {
            // Cassandra caída o sin datos de conexión: se avisa en vez de devolver una
            // serie vacía que parecería "el producto nunca ha cambiado de precio"
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Cassandra no esta disponible: sin historial de precios");
        }

        List<PreciosEstadisticasDto.Punto> serie = puntos.get();
        if (serie.isEmpty()) {
            return new PreciosEstadisticasDto(productoId, 0, null, null, null, null, null, serie);
        }
        double minimo = serie.stream().mapToDouble(PreciosEstadisticasDto.Punto::precio).min().orElse(0);
        double maximo = serie.stream().mapToDouble(PreciosEstadisticasDto.Punto::precio).max().orElse(0);
        double media = serie.stream().mapToDouble(PreciosEstadisticasDto.Punto::precio).average().orElse(0);
        // La serie llega ordenada del más reciente al más antiguo
        double ultimo = serie.get(0).precio();
        double masAntiguo = serie.get(serie.size() - 1).precio();
        Double variacion = serie.size() < 2 || masAntiguo == 0 ? null
                : redondea((ultimo - masAntiguo) * 100 / masAntiguo);

        return new PreciosEstadisticasDto(productoId, serie.size(),
                redondea(minimo), redondea(maximo), redondea(media),
                redondea(ultimo), variacion, serie);
    }

    // ------------------------------------------------------------------ utilidades

    /** Pedidos vivos dentro de la ventana [desde, hasta] inclusive. */
    private List<Pedido> enVentana(LocalDate desde, LocalDate hasta) {
        LocalDateTime inicio = desde.atStartOfDay();
        LocalDateTime fin = hasta.plusDays(1).atStartOfDay();
        return pedidosRepository.findAll().stream()
                .filter(p -> !Boolean.TRUE.equals(p.getIsDeleted()))
                .filter(p -> p.getCreatedAt() != null
                        && !p.getCreatedAt().isBefore(inicio)
                        && p.getCreatedAt().isBefore(fin))
                .toList();
    }

    private List<LineaPedido> nullSafe(Pedido pedido) {
        return pedido.getLineasPedido() == null ? List.of() : pedido.getLineasPedido();
    }

    private double totalDe(Pedido pedido) {
        return pedido.getTotal() == null ? 0.0 : pedido.getTotal();
    }

    private String nombreDeProducto(Long idProducto) {
        return productosRepository.findById(idProducto)
                .map(p -> (p.getMarca() == null ? "" : p.getMarca() + " ")
                        + (p.getModelo() == null ? "" : p.getModelo()))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .orElse("(producto borrado " + idProducto + ")");
    }

    private String clavePeriodo(LocalDate dia, String agrupar) {
        return switch (agrupar) {
            case "dia" -> dia.toString();
            case "semana" -> String.format("%04d-W%02d",
                    dia.get(WeekFields.ISO.weekBasedYear()),
                    dia.get(WeekFields.ISO.weekOfWeekBasedYear()));
            default -> String.format("%04d-%02d", dia.getYear(), dia.getMonthValue());
        };
    }

    private LocalDate siguiente(LocalDate dia, String agrupar) {
        return switch (agrupar) {
            case "dia" -> dia.plusDays(1);
            case "semana" -> dia.plusWeeks(1);
            default -> dia.plusMonths(1);
        };
    }

    private double redondea(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }
}
