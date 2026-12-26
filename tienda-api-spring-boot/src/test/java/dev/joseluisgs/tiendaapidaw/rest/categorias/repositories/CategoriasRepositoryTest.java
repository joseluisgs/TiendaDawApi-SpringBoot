package dev.joseluisgs.tiendaapidaw.rest.categorias.repositories;

import dev.joseluisgs.tiendaapidaw.rest.categorias.models.Categoria;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.cache.test.autoconfigure.AutoConfigureCache;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;


@DataJpaTest
@AutoConfigureCache // Boot 4 lo quitó del slice: sin él, @EnableCaching no encuentra CacheManager
class CategoriasRepositoryTest {
    //Damos por hecho que funciona bien, ya que es un repositorio de Spring Data JPA
    // OJO: id = null. Con @GeneratedValue(UUID), un id prefijado hace que Hibernate la trate
    // como detached ("detached entity passed to persist" / "Row was updated or deleted…"),
    // porque en el slice @DataJpaTest no existe ninguna fila con ese id. Dejamos que genere el id.
    private final Categoria categoria = new Categoria(null, "TEST", LocalDateTime.now(), LocalDateTime.now(), false);

    @Autowired
    private CategoriasRepository repository;
    @Autowired
    private TestEntityManager entityManager; // EntityManager para hacer las pruebas

    @BeforeEach
    void setUp() {
        // Vamos a salvar una categoria.
        // OJO: merge() con un id prefijado sobre una BD vacía lanza OptimisticLockException
        // (el SELECT no encuentra la fila): usamos persist() para que la instancia pase a ser
        // gestionada y el id generado se escriba en el propio objeto.
        entityManager.persist(categoria);
        entityManager.flush();
    }

    @Test
    void findAll() {
        // Act
        List<Categoria> categorias = repository.findAll();

        // Assert
        assertAll("findAll",
                () -> assertNotNull(categorias),
                () -> assertFalse(categorias.isEmpty()),
                () -> assertFalse(categorias.isEmpty())
        );
    }

    @Test
    void findAllByNombre() {
        // Act
        List<Categoria> categorias = repository.findAllByNombreContainingIgnoreCase("TEST");

        // Assert
        assertAll("findAllByNombre",
                () -> assertNotNull(categorias),
                () -> assertFalse(categorias.isEmpty()),
                () -> assertEquals("TEST", categorias.get(0).getNombre())
        );
    }

    @Test
    void findByID() {
        // Act
        Categoria categoriaRes = repository.findById(categoria.getId()).orElse(null);

        // Assert
        assertAll("findById",
                () -> assertNotNull(categoriaRes),
                () -> assertEquals("TEST", categoriaRes.getNombre())
        );
    }

    @Test
    void findByIdNotFound() {
        // Act
        Categoria categoria = repository.findById(UUID.fromString("b3d4931d-c1c0-468b-a4b6-9814017a733a")).orElse(null);

        // Assert
        assertNull(categoria);
    }

    @Test
    void save() {
        // Act: una categoria NUEVA (sin id -> lo genera @GeneratedValue; con id fijo Hibernate
        // la trataria como detached y fallaria el merge)
        Categoria categoria = repository.save(new Categoria(null, "TEST2", LocalDateTime.now(), LocalDateTime.now(), false));

        // Assert
        assertAll("save",
                () -> assertNotNull(categoria),
                () -> assertNotNull(categoria.getId()),
                () -> assertEquals("TEST2", categoria.getNombre())
        );
    }

    @Test
    void update() {
        // Act
        var categoriaRes = repository.findById(categoria.getId()).orElse(null);
        Categoria categoriaActualizada = repository.save(new Categoria(categoriaRes.getId(), "TEST3", LocalDateTime.now(), LocalDateTime.now(), false));

        // Assert
        assertAll("update",
                () -> assertNotNull(categoriaActualizada),
                () -> assertEquals("TEST3", categoriaActualizada.getNombre())
        );
    }

    @Test
    void delete() {
        // Act
        var categoriaRes = repository.findById(categoria.getId()).orElse(null);
        repository.delete(categoriaRes);
        Categoria categoriaBorrada = repository.findById(categoria.getId()).orElse(null);

        // Assert
        assertNull(categoriaBorrada);
    }

}
