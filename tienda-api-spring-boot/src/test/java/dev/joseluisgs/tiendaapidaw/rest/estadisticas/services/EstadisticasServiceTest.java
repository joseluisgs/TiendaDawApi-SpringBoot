package dev.joseluisgs.tiendaapidaw.rest.estadisticas.services;


import dev.joseluisgs.tiendaapidaw.config.cassandra.CassandraHistorialService;
import dev.joseluisgs.tiendaapidaw.rest.categorias.models.Categoria;
import dev.joseluisgs.tiendaapidaw.rest.categorias.repositories.CategoriasRepository;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.CategoriasEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ClientesEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.InventarioDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.PreciosEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ProductosMasVendidosDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.ResumenEstadisticasDto;
import dev.joseluisgs.tiendaapidaw.rest.estadisticas.dto.VentasSerieDto;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.models.Cliente;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.models.Direccion;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.models.LineaPedido;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.models.Pedido;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.repositories.PedidosRepository;
import dev.joseluisgs.tiendaapidaw.rest.productos.exceptions.ProductoNotFound;
import dev.joseluisgs.tiendaapidaw.rest.productos.models.Producto;
import dev.joseluisgs.tiendaapidaw.rest.productos.repositories.ProductosRepository;
import dev.joseluisgs.tiendaapidaw.rest.users.repositories.UsersRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * T52 — reglas de negocio de todas las vistas de estadísticas.
 * <p>
 * Los datos se montan a mano para no depender de la base: son agregaciones puras.
 */
@ExtendWith(MockitoExtension.class)
class EstadisticasServiceTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 1, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 12, 31);

    @Mock
    private PedidosRepository pedidosRepository;
    @Mock
    private ProductosRepository productosRepository;
    @Mock
    private CategoriasRepository categoriasRepository;
    @Mock
    private UsersRepository usersRepository;
    @Mock
    private CassandraHistorialService historial;

    @InjectMocks
    private EstadisticasServiceImpl service;

    // ------------------------------------------------------------------ utilidades

    private LineaPedido linea(Long idProducto, int unidades, double total) {
        LineaPedido linea = new LineaPedido();
        linea.setIdProducto(idProducto);
        linea.setCantidad(unidades);
        linea.setTotal(total);
        linea.setPrecioProducto(total / unidades);
        return linea;
    }

    private Cliente cliente(String nombre, String email) {
        Direccion direccion = Direccion.builder()
                .calle("Calle Test").numero("1").ciudad("Madrid")
                .provincia("Madrid").pais("Espana").codigoPostal("28001")
                .build();
        return new Cliente(nombre, email, "600000000", direccion);
    }

    private Pedido pedido(double total, LocalDateTime fecha, List<LineaPedido> lineas) {
        Pedido pedido = new Pedido();
        // OJO: setTotal() recalcula el total SUMANDO las líneas, así que el total
        // tiene que venir de ahí y no de un setTotal() directo.
        List<LineaPedido> lineasFinales = lineas.isEmpty() ? List.of(linea(1L, 1, total)) : lineas;
        pedido.setLineasPedido(lineasFinales);
        pedido.setCreatedAt(fecha);
        pedido.setCliente(cliente("Cliente Test", "cliente@test.com"));
        pedido.setIsDeleted(false);
        return pedido;
    }

    private Producto producto(Long id, String marca, int stock, double precio, Categoria categoria) {
        Producto producto = Producto.builder()
                .id(id).marca(marca).modelo("Modelo").descripcion("desc")
                .precio(precio).stock(stock).categoria(categoria).isDeleted(false)
                .build();
        return producto;
    }

    // ------------------------------------------------------------------ resumen

    @Test
    @DisplayName("Resumen: suma solo los pedidos vivos de la ventana y cuenta el catálogo")
    void resumen_sumaLaVentana() {
        Pedido uno = pedido(100.0, LocalDateTime.of(2026, 6, 1, 10, 0), List.of());
        Pedido dos = pedido(50.0, LocalDateTime.of(2026, 6, 2, 10, 0), List.of());
        Pedido fuera = pedido(999.0, LocalDateTime.of(2020, 1, 1, 10, 0), List.of());
        Pedido borrado = pedido(777.0, LocalDateTime.of(2026, 6, 3, 10, 0), List.of());
        borrado.setIsDeleted(true);
        when(pedidosRepository.findAll()).thenReturn(List.of(uno, dos, fuera, borrado));
        when(productosRepository.count()).thenReturn(3L);
        when(categoriasRepository.count()).thenReturn(2L);
        when(usersRepository.count()).thenReturn(4L);

        ResumenEstadisticasDto resumen = service.resumen(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30));

        assertEquals(2, resumen.ventas().pedidos());
        assertEquals(150.0, resumen.ventas().recaudacion());
        assertEquals(75.0, resumen.ventas().ticketMedio());
        assertEquals(3, resumen.productos());
        assertEquals(2, resumen.categorias());
        assertEquals(4, resumen.usuarios());
        assertEquals(30, resumen.periodo().dias());
    }

    @Test
    @DisplayName("Resumen sin pedidos: todo a cero y sin división por cero")
    void resumen_sinPedidos() {
        when(pedidosRepository.findAll()).thenReturn(List.of());
        when(productosRepository.count()).thenReturn(0L);
        when(categoriasRepository.count()).thenReturn(0L);
        when(usersRepository.count()).thenReturn(0L);

        ResumenEstadisticasDto resumen = service.resumen(null, null);

        assertEquals(0, resumen.ventas().pedidos());
        assertEquals(0.0, resumen.ventas().ticketMedio());
        assertEquals(LocalDate.of(1970, 1, 1), resumen.periodo().desde());
    }

    // ------------------------------------------------------------------ serie

    @Test
    @DisplayName("Serie por día: rellena los días sin ventas con ceros")
    void ventas_porDia_rellenaHuecos() {
        Pedido dia1 = pedido(30.0, LocalDateTime.of(2026, 6, 1, 12, 0), List.of());
        when(pedidosRepository.findAll()).thenReturn(List.of(dia1));

        VentasSerieDto serie = service.ventas(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 4), "dia");

        assertEquals("dia", serie.agrupar());
        assertEquals(4, serie.series().size());
        assertEquals(1, serie.series().get(0).pedidos());
        assertEquals(0, serie.series().get(1).pedidos());
        assertEquals("2026-06-04", serie.series().get(3).periodo());
        assertEquals(1, serie.totales().pedidos());
        assertEquals(30.0, serie.totales().recaudacion());
    }

    @Test
    @DisplayName("Serie por mes: agrupa en yyyy-MM")
    void ventas_porMes_agrupa() {
        Pedido junio = pedido(10.0, LocalDateTime.of(2026, 6, 15, 12, 0), List.of());
        Pedido julio = pedido(20.0, LocalDateTime.of(2026, 7, 1, 12, 0), List.of());
        when(pedidosRepository.findAll()).thenReturn(List.of(junio, julio));

        VentasSerieDto serie = service.ventas(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 7, 31), "mes");

        assertEquals(2, serie.series().size());
        assertEquals("2026-06", serie.series().get(0).periodo());
        assertEquals(30.0, serie.totales().recaudacion());
    }

    @Test
    @DisplayName("Serie con agrupación inválida → 400")
    void ventas_agruparInvalido_lanza400() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.ventas(DESDE, HASTA, "trimestre"));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    // ------------------------------------------------------------------ rankings

    @Test
    @DisplayName("Productos más vendidos: ordena por unidades y limita el top")
    void productosMasVendidos_porUnidades() {
        Pedido pedido = pedido(100.0, LocalDateTime.of(2026, 6, 1, 12, 0), List.of(
                linea(1L, 5, 50.0), linea(2L, 2, 30.0), linea(3L, 9, 20.0)));
        when(pedidosRepository.findAll()).thenReturn(List.of(pedido));
        when(productosRepository.findById(1L)).thenReturn(Optional.of(producto(1L, "Nike", 3, 10.0, null)));
        when(productosRepository.findById(2L)).thenReturn(Optional.of(producto(2L, "Adidas", 3, 10.0, null)));
        when(productosRepository.findById(3L)).thenReturn(Optional.empty());

        ProductosMasVendidosDto ranking = service.productosMasVendidos(DESDE, HASTA, "unidades", 2);

        assertEquals("unidades", ranking.orden());
        assertEquals(2, ranking.productos().size());
        assertEquals(1, ranking.productos().get(0).pos());
        assertEquals(9, ranking.productos().get(0).unidades());
        assertEquals("(producto borrado 3)", ranking.productos().get(0).nombre());
        assertEquals(2, ranking.productos().get(1).pos());
    }

    @Test
    @DisplayName("Productos más vendidos: ordena por recaudación")
    void productosMasVendidos_porRecaudacion() {
        Pedido pedido = pedido(100.0, LocalDateTime.of(2026, 6, 1, 12, 0), List.of(
                linea(1L, 5, 50.0), linea(2L, 2, 30.0)));
        when(pedidosRepository.findAll()).thenReturn(List.of(pedido));
        when(productosRepository.findById(1L)).thenReturn(Optional.of(producto(1L, "Nike", 3, 10.0, null)));
        when(productosRepository.findById(2L)).thenReturn(Optional.of(producto(2L, "Adidas", 3, 10.0, null)));

        ProductosMasVendidosDto ranking = service.productosMasVendidos(DESDE, HASTA, "recaudacion", 10);

        assertEquals(2, ranking.productos().size());
        assertEquals(1L, ranking.productos().get(0).productoId());
        assertTrue(ranking.productos().get(0).porcentaje() > ranking.productos().get(1).porcentaje());
    }

    @Test
    @DisplayName("Productos más vendidos con orden inválido → 400")
    void productosMasVendidos_ordenInvalido_lanza400() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.productosMasVendidos(DESDE, HASTA, "importe", 5));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    @DisplayName("Productos más vendidos sin datos: lista vacía")
    void productosMasVendidos_sinDatos() {
        when(pedidosRepository.findAll()).thenReturn(List.of());

        ProductosMasVendidosDto ranking = service.productosMasVendidos(DESDE, HASTA, "unidades", 5);

        assertTrue(ranking.productos().isEmpty());
    }

    // ------------------------------------------------------------------ categorías

    @Test
    @DisplayName("Categorías: reparte la recaudación y las que no venden salen con ceros")
    void categorias_reparteYRellenaCeros() {
        Categoria deportes = Categoria.builder().id(UUID.randomUUID()).nombre("DEPORTES").build();
        Categoria comida = Categoria.builder().id(UUID.randomUUID()).nombre("COMIDA").build();
        when(categoriasRepository.findAll()).thenReturn(List.of(deportes, comida));
        when(productosRepository.findAll()).thenReturn(List.of(
                producto(1L, "Nike", 3, 10.0, deportes),
                producto(2L, "Barra", 3, 5.0, comida)));
        Pedido pedido = pedido(60.0, LocalDateTime.of(2026, 6, 1, 12, 0), List.of(
                linea(1L, 4, 40.0), linea(2L, 2, 20.0)));
        when(pedidosRepository.findAll()).thenReturn(List.of(pedido));

        CategoriasEstadisticasDto resultado = service.categorias(DESDE, HASTA);

        assertEquals(2, resultado.categorias().size());
        assertEquals("DEPORTES", resultado.categorias().get(0).nombre());
        assertEquals(40.0, resultado.categorias().get(0).recaudacion());
        assertEquals(100.0, resultado.categorias().get(0).porcentaje() + resultado.categorias().get(1).porcentaje());
    }

    @Test
    @DisplayName("Categorías sin datos: salen con ceros")
    void categorias_sinVentas() {
        Categoria deportes = Categoria.builder().id(UUID.randomUUID()).nombre("DEPORTES").build();
        when(categoriasRepository.findAll()).thenReturn(List.of(deportes));
        when(productosRepository.findAll()).thenReturn(List.of());
        when(pedidosRepository.findAll()).thenReturn(List.of());

        CategoriasEstadisticasDto resultado = service.categorias(DESDE, HASTA);

        assertEquals(1, resultado.categorias().size());
        assertEquals(0.0, resultado.categorias().get(0).recaudacion());
    }

    // ------------------------------------------------------------------ inventario

    @Test
    @DisplayName("Inventario: valor del stock, agotados, bajo stock y borrados fuera")
    void inventario_calcula() {
        Categoria sinCategoria = null;
        Producto borrado = producto(4L, "Borrado", 5, 99.0, sinCategoria);
        borrado.setIsDeleted(true);
        when(productosRepository.findAll()).thenReturn(List.of(
                producto(1L, "Nike", 10, 100.0, sinCategoria),
                producto(2L, "Barra", 0, 5.0, sinCategoria),
                producto(3L, "Gorra", 3, 20.0, sinCategoria),
                borrado));

        InventarioDto inventario = service.inventario(5);

        assertEquals(3, inventario.total());                 // el borrado no cuenta
        assertEquals(100.0 * 10 + 5.0 * 0 + 20.0 * 3, inventario.valor());
        assertEquals(1, inventario.agotados());
        assertEquals(1, inventario.bajoStock());
        assertEquals(5, inventario.stockMax());
    }

    // ------------------------------------------------------------------ clientes

    @Test
    @DisplayName("Clientes: agrupa por email y ordena por gasto")
    void clientes_agrupaYOrdena() {
        Pedido primero = pedido(100.0, LocalDateTime.of(2026, 6, 1, 12, 0), List.of());
        primero.setCliente(cliente("Ana", "ana@test.com"));
        Pedido segundo = pedido(50.0, LocalDateTime.of(2026, 6, 2, 12, 0), List.of());
        segundo.setCliente(cliente("Ana", "ana@test.com"));
        Pedido tercero = pedido(10.0, LocalDateTime.of(2026, 6, 3, 12, 0), List.of());
        tercero.setCliente(cliente("Beto", "beto@test.com"));
        when(pedidosRepository.findAll()).thenReturn(List.of(primero, segundo, tercero));

        ClientesEstadisticasDto resultado = service.clientes(DESDE, HASTA, 10);

        assertEquals(2, resultado.clientes().size());
        assertEquals("ana@test.com", resultado.clientes().get(0).email());
        assertEquals(2, resultado.clientes().get(0).pedidos());
        assertEquals(150.0, resultado.clientes().get(0).gasto());
        assertEquals(2, resultado.clientes().get(1).pos());
    }

    @Test
    @DisplayName("Clientes: el top limita el número de filas")
    void clientes_respetaElTop() {
        Pedido ana = pedido(50.0, LocalDateTime.of(2026, 6, 1, 12, 0), List.of());
        ana.setCliente(cliente("Ana", "ana@test.com"));
        Pedido beto = pedido(40.0, LocalDateTime.of(2026, 6, 1, 12, 0), List.of());
        beto.setCliente(cliente("Beto", "beto@test.com"));
        Pedido carla = pedido(30.0, LocalDateTime.of(2026, 6, 1, 12, 0), List.of());
        carla.setCliente(cliente("Carla", "carla@test.com"));
        when(pedidosRepository.findAll()).thenReturn(List.of(ana, beto, carla));

        ClientesEstadisticasDto resultado = service.clientes(DESDE, HASTA, 2);

        assertEquals(2, resultado.clientes().size());
        assertEquals("ana@test.com", resultado.clientes().get(0).email());
    }

    // ------------------------------------------------------------------ precios (Cassandra)

    @Test
    @DisplayName("Precios: producto inexistente → 404")
    void precios_productoInexistente_lanza404() {
        when(productosRepository.existsById(999L)).thenReturn(false);

        assertThrows(ProductoNotFound.class, () -> service.precios(999L, DESDE, HASTA));
    }

    @Test
    @DisplayName("Precios sin productoId → 400")
    void precios_sinProducto_lanza400() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.precios(null, DESDE, HASTA));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    @DisplayName("Precios con Cassandra caída → 503 (no una serie vacía engañosa)")
    void precios_sinCassandra_lanza503() {
        when(productosRepository.existsById(1L)).thenReturn(true);
        when(historial.historialPrecios(anyLong(),
                any(), any()))
                .thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.precios(1L, DESDE, HASTA));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }

    @Test
    @DisplayName("Precios con datos: mínimo, máximo, media, último y variación")
    void precios_conSerie() {
        when(productosRepository.existsById(1L)).thenReturn(true);
        when(historial.historialPrecios(eq(1L),
                any(), any()))
                .thenReturn(Optional.of(List.of(
                        new PreciosEstadisticasDto.Punto(Instant.parse("2026-06-10T00:00:00Z"), 120.0),
                        new PreciosEstadisticasDto.Punto(Instant.parse("2026-06-01T00:00:00Z"), 100.0))));

        PreciosEstadisticasDto resultado = service.precios(1L, DESDE, HASTA);

        assertEquals(2, resultado.puntos());
        assertEquals(100.0, resultado.minimo());
        assertEquals(120.0, resultado.maximo());
        assertEquals(110.0, resultado.media());
        assertEquals(120.0, resultado.ultimo());
        assertEquals(20.0, resultado.variacionPorcentual());
    }

    @Test
    @DisplayName("Precios sin puntos: todo nulo y sin variación")
    void precios_serieVacia() {
        when(productosRepository.existsById(1L)).thenReturn(true);
        when(historial.historialPrecios(eq(1L),
                any(), any()))
                .thenReturn(Optional.of(List.of()));

        PreciosEstadisticasDto resultado = service.precios(1L, DESDE, HASTA);

        assertEquals(0, resultado.puntos());
        assertNull(resultado.minimo());
        assertNull(resultado.variacionPorcentual());
    }
}

