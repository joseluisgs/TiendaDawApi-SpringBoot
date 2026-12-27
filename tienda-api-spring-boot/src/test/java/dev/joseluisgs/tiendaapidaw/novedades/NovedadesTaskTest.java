package dev.joseluisgs.tiendaapidaw.novedades;

import dev.joseluisgs.tiendaapidaw.mail.service.EmailService;
import dev.joseluisgs.tiendaapidaw.rest.productos.models.Producto;
import dev.joseluisgs.tiendaapidaw.rest.productos.services.ProductosService;
import dev.joseluisgs.tiendaapidaw.rest.users.models.User;
import dev.joseluisgs.tiendaapidaw.rest.users.services.UsersService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests de la tarea programada que envia el correo de novedades a los
 * usuarios activos cuando hay productos nuevos desde la ultima ejecucion.
 * Los correos salen en un hilo aparte, por lo que las verificaciones
 * esperan (timeout) a que el hilo termine.
 */
@ExtendWith(MockitoExtension.class)
class NovedadesTaskTest {

    private static final String ASUNTO = "Novedades de productos en la tienda";

    @Mock
    private ProductosService productosService;

    @Mock
    private EmailService emailService;

    @Mock
    private UsersService usersService;

    private NovedadesTask task;

    @BeforeEach
    void setUp() {
        task = new NovedadesTask(productosService, emailService, usersService);
    }

    private Producto productoNuevo(String marca, String imagen) {
        return Producto.builder()
                .marca(marca)
                .modelo("Modelo " + marca)
                .descripcion("Descripcion de " + marca)
                .precio(100.0)
                .imagen(imagen)
                .build();
    }

    @Test
    void sinProductosNuevosNoEnviaNada() {
        when(productosService.findByCreatedAtBetween(any(), any())).thenReturn(List.of());

        task.enviarCorreoNovedades();

        // Sin novedades no se piden usuarios ni se manda ningun correo
        verify(usersService, never()).findAllActiveUsers();
        verify(emailService, after(200).never()).sendHtmlEmail(anyString(), anyString(), anyString());
    }

    @Test
    void conProductosNuevosEnviaElCorreoSoloAQuienTieneEmail() {
        // Una imagen nula debe sustituirse por la por defecto en el html
        Producto sinImagen = productoNuevo("Babolat", null);
        Producto conImagen = productoNuevo("Wilson", "https://example.com/wilson.jpg");
        when(productosService.findByCreatedAtBetween(any(), any()))
                .thenReturn(List.of(sinImagen, conImagen));

        User conEmail = User.builder().id(1L).username("ana").email("ana@tienda.dev").build();
        User sinEmail = User.builder().id(2L).username("luis").email(null).build();
        when(usersService.findAllActiveUsers()).thenReturn(List.of(conEmail, sinEmail));

        task.enviarCorreoNovedades();

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(emailService, timeout(5000).times(1))
                .sendHtmlEmail(eq("ana@tienda.dev"), eq(ASUNTO), html.capture());

        String cuerpo = html.getValue();
        assertTrue(cuerpo.contains("Babolat"), "Debe incluir la marca del producto nuevo");
        assertTrue(cuerpo.contains(Producto.IMAGE_DEFAULT), "Sin imagen se usa la por defecto");
        assertTrue(cuerpo.contains("Total de nuevos productos: <b>2</b>"),
                "Debe contar los productos nuevos");
    }

    @Test
    void usuarioConEmailEnBlancoNoRecibeElCorreo() {
        when(productosService.findByCreatedAtBetween(any(), any()))
                .thenReturn(List.of(productoNuevo("Babolat", null)));
        User enBlanco = User.builder().id(3L).username("pepe").email("   ").build();
        when(usersService.findAllActiveUsers()).thenReturn(List.of(enBlanco));

        task.enviarCorreoNovedades();

        verify(emailService, after(300).never()).sendHtmlEmail(anyString(), anyString(), anyString());
    }

    @Test
    void laSegundaEjecucionConsultaDesdeLaAnterior() {
        when(productosService.findByCreatedAtBetween(any(), any()))
                .thenReturn(List.of())
                .thenReturn(List.of());

        task.enviarCorreoNovedades();
        task.enviarCorreoNovedades();

        ArgumentCaptor<LocalDateTime> desde = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(productosService, times(2)).findByCreatedAtBetween(desde.capture(), any());

        List<LocalDateTime> inicios = desde.getAllValues();
        assertTrue(inicios.get(1).isAfter(inicios.get(0)),
                "La segunda ejecucion debe empezar donde acabo la primera");
    }

    @Test
    void unFalloAlEnviarNoRompeLaTarea() {
        when(productosService.findByCreatedAtBetween(any(), any()))
                .thenReturn(List.of(productoNuevo("Babolat", null)));
        User conEmail = User.builder().id(1L).username("ana").email("ana@tienda.dev").build();
        when(usersService.findAllActiveUsers()).thenReturn(List.of(conEmail));
        doThrow(new RuntimeException("Fallo de red"))
                .when(emailService).sendHtmlEmail(anyString(), anyString(), anyString());

        // El hilo captura la excepcion: la tarea no debe propagarla
        task.enviarCorreoNovedades();

        verify(emailService, timeout(5000)).sendHtmlEmail(anyString(), anyString(), anyString());
    }
}
