package dev.joseluisgs.tiendaapidaw.utils.pagination;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests de los headers Link de paginacion (RFC 8288): segun la pagina en la
 * que se este hay que generar next, prev, first y last, separados por comas.
 * Es el util que usan los controladores REST para el header "link".
 */
class PaginationLinksUtilsTest {

    private final PaginationLinksUtils utils = new PaginationLinksUtils();

    private UriComponentsBuilder builder() {
        return UriComponentsBuilder.newInstance()
                .scheme("http")
                .host("localhost")
                .path("/v1/productos");
    }

    /**
     * Pagina de 10 en 10 con 30 elementos en total: 3 paginas (0, 1 y 2).
     */
    private PageImpl<String> paginaDe(int numero) {
        return new PageImpl<>(List.of("a", "b"), PageRequest.of(numero, 10), 30);
    }

    @Test
    void primeraPaginaGeneraNextYLastPeroNiPrevNiFirst() {
        String header = utils.createLinkHeader(paginaDe(0), builder());

        assertTrue(header.contains("rel=\"next\""), header);
        assertTrue(header.contains("rel=\"last\""), header);
        assertFalse(header.contains("rel=\"prev\""), header);
        assertFalse(header.contains("rel=\"first\""), header);
    }

    @Test
    void paginaDelMedioGeneraLosCuatroRelSeparadosPorComas() {
        String header = utils.createLinkHeader(paginaDe(1), builder());

        assertTrue(header.contains("rel=\"next\""), header);
        assertTrue(header.contains("rel=\"prev\""), header);
        assertTrue(header.contains("rel=\"first\""), header);
        assertTrue(header.contains("rel=\"last\""), header);
        assertTrue(header.contains(", <"), "los rel van separados por coma: " + header);
    }

    @Test
    void ultimaPaginaGeneraPrevYFirstPeroNiNextNiLast() {
        String header = utils.createLinkHeader(paginaDe(2), builder());

        assertFalse(header.contains("rel=\"next\""), header);
        assertFalse(header.contains("rel=\"last\""), header);
        assertTrue(header.contains("rel=\"prev\""), header);
        assertTrue(header.contains("rel=\"first\""), header);
    }

    @Test
    void paginaUnicaNoGeneraNingunEnlace() {
        PageImpl<String> unica = new PageImpl<>(List.of("a"), PageRequest.of(0, 10), 1);

        String header = utils.createLinkHeader(unica, builder());

        assertTrue(header.isEmpty(), "una pagina unica no lleva enlaces: [" + header + "]");
    }
}
