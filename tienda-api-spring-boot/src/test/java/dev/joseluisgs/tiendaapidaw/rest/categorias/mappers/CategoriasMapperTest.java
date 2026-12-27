package dev.joseluisgs.tiendaapidaw.rest.categorias.mappers;

import dev.joseluisgs.tiendaapidaw.rest.categorias.dto.CategoriaRequest;
import dev.joseluisgs.tiendaapidaw.rest.categorias.models.Categoria;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CategoriasMapperTest {
    private final Categoria categoria = new Categoria(UUID.fromString("b3d4931d-c1c0-468b-a4b6-9814017a7339"), "TEST", LocalDateTime.now(), LocalDateTime.now(), false);

    // Inyectamos el mapper
    private final CategoriasMapper categoriaMapper = new CategoriasMapper();

    private final CategoriaRequest categoriaRequest = new CategoriaRequest("TEST", false);

    @Test
    public void whenToCategoria_thenReturnCategoria() {
        Categoria mappedCategoria = categoriaMapper.toCategoria(categoriaRequest);

        assertAll("whenToCategoria_thenReturnCategoria",
                () -> assertEquals(categoriaRequest.getNombre(), mappedCategoria.getNombre()),
                () -> assertEquals(categoriaRequest.getIsDeleted(), mappedCategoria.getIsDeleted())
        );
    }

    @Test
    public void whenToCategoriaWithExistingCategoria_thenReturnUpdatedCategoria() {
        CategoriaRequest cambios = new CategoriaRequest("ACTUALIZADA", true);

        Categoria actualizada = categoriaMapper.toCategoria(cambios, categoria);

        assertAll("whenToCategoriaWithExistingCategoria_thenReturnUpdatedCategoria",
                () -> assertEquals("ACTUALIZADA", actualizada.getNombre()),
                () -> assertEquals(Boolean.TRUE, actualizada.getIsDeleted()),
                () -> assertEquals(categoria.getId(), actualizada.getId()),
                () -> assertEquals(categoria.getCreatedAt(), actualizada.getCreatedAt())
        );
    }

    /**
     * Si la peticion viene sin nombre ni isDeleted (PATCH parcial), el mapper
     * tiene que conservar los valores que ya tenia la categoria.
     */
    @Test
    public void whenToCategoriaWithNulls_thenKeepExistingValues() {
        CategoriaRequest sinCambios = new CategoriaRequest(null, null);

        Categoria conservada = categoriaMapper.toCategoria(sinCambios, categoria);

        assertAll("whenToCategoriaWithNulls_thenKeepExistingValues",
                () -> assertEquals(categoria.getNombre(), conservada.getNombre()),
                () -> assertEquals(categoria.getIsDeleted(), conservada.getIsDeleted()),
                () -> assertEquals(categoria.getId(), conservada.getId())
        );
    }
}
