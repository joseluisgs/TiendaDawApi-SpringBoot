package dev.joseluisgs.tiendaapidaw.rest.storage.services;

import dev.joseluisgs.tiendaapidaw.rest.storage.exceptions.StorageBadRequest;
import dev.joseluisgs.tiendaapidaw.rest.storage.exceptions.StorageInternal;
import dev.joseluisgs.tiendaapidaw.rest.storage.exceptions.StorageNotFound;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests del almacenamiento de imagenes en disco: guardado, listado,
 * carga, borrado y, sobre todo, las validaciones de seguridad (ficheros
 * vacios y rutas relativas que intentan salir del directorio).
 */
class FileSystemStorageServiceTest {

    @TempDir
    Path tempDir;

    private FileSystemStorageService service;

    @BeforeEach
    void setUp() {
        service = new FileSystemStorageService(tempDir.toString());
    }

    private MockMultipartFile fichero(String nombre, byte[] contenido) {
        return new MockMultipartFile("imagen", nombre, "image/jpeg", contenido);
    }

    @Test
    void initCreaElDirectorioDeAlmacenamiento() {
        Path raiz = tempDir.resolve("almacen");
        FileSystemStorageService nuevo = new FileSystemStorageService(raiz.toString());

        nuevo.init();

        assertTrue(Files.isDirectory(raiz), "init debe crear el directorio si no existe");
    }

    @Test
    void initConUnaRutaImposibleLanzaErrorInterno() throws Exception {
        // La ruta apunta dentro de un fichero normal: no se puede crear
        Path ficheroNormal = tempDir.resolve("fichero.txt");
        Files.createFile(ficheroNormal);
        FileSystemStorageService nuevo = new FileSystemStorageService(
                ficheroNormal.resolve("subdirectorio").toString());

        assertThrows(StorageInternal.class, nuevo::init);
    }

    @Test
    void storeGuardaElFicheroConNombreUnico() throws Exception {
        service.init();
        byte[] contenido = "hola".getBytes();

        String guardado = service.store(fichero("foto.jpg", contenido));

        assertTrue(guardado.endsWith(".jpg"), "Conserva la extension: " + guardado);
        assertTrue(guardado.contains("foto"), "Conserva el nombre original: " + guardado);
        Path enDisco = tempDir.resolve(guardado);
        assertTrue(Files.exists(enDisco), "El fichero debe estar en disco");
        assertArrayEquals(contenido, Files.readAllBytes(enDisco));
    }

    @Test
    void storeDeUnFicheroVacioLanzaErrorDeValidacion() {
        service.init();

        assertThrows(StorageBadRequest.class,
                () -> service.store(fichero("vacio.jpg", new byte[0])));
    }

    @Test
    void storeDeUnaRutaRelativaFueraDelDirectorioLanzaErrorDeSeguridad() {
        service.init();

        // Intent clasico de path traversal: salirse del directorio de subidas
        assertThrows(StorageBadRequest.class,
                () -> service.store(fichero("..\\..\\evil.txt", "contenido".getBytes())));
    }

    @Test
    void storeSinDirectorioInicializadoLanzaErrorInterno() {
        FileSystemStorageService sinInit = new FileSystemStorageService(
                tempDir.resolve("no-existe").toString());

        assertThrows(StorageInternal.class,
                () -> sinInit.store(fichero("foto.jpg", "contenido".getBytes())));
    }

    @Test
    void loadAllDevuelveLosFicherosGuardados() {
        service.init();
        service.store(fichero("uno.jpg", "1".getBytes()));
        service.store(fichero("dos.jpg", "2".getBytes()));

        List<String> nombres = service.loadAll()
                .map(ruta -> ruta.getFileName().toString())
                .toList();

        assertEquals(2, nombres.size());
        assertTrue(nombres.stream().anyMatch(n -> n.endsWith("uno.jpg")),
                "Debe estar el fichero uno: " + nombres);
        assertTrue(nombres.stream().anyMatch(n -> n.endsWith("dos.jpg")),
                "Debe estar el fichero dos: " + nombres);
    }

    @Test
    void loadAllSinDirectorioLanzaErrorInterno() {
        FileSystemStorageService sinInit = new FileSystemStorageService(
                tempDir.resolve("no-existe").toString());

        assertThrows(StorageInternal.class, sinInit::loadAll);
    }

    @Test
    void loadDevuelveLaRutaDelFichero() {
        Path esperado = tempDir.resolve("foto.jpg");

        assertEquals(esperado, service.load("foto.jpg"));
    }

    @Test
    void loadAsResourceDevuelveElFicheroExistente() {
        service.init();
        String guardado = service.store(fichero("foto.jpg", "contenido".getBytes()));

        Resource recurso = service.loadAsResource(guardado);

        assertTrue(recurso.exists(), "El recurso debe existir");
        assertEquals(guardado, recurso.getFilename());
    }

    @Test
    void loadAsResourceDeUnFicheroInexistenteLanzaNotFound() {
        service.init();

        assertThrows(StorageNotFound.class, () -> service.loadAsResource("no-existe.jpg"));
    }

    @Test
    void deleteBorraElFicheroDelDisco() {
        service.init();
        String guardado = service.store(fichero("foto.jpg", "contenido".getBytes()));

        service.delete(guardado);

        assertFalse(Files.exists(tempDir.resolve(guardado)), "El fichero debe desaparecer");
    }

    @Test
    void deleteDeUnDirectorioNoVacioLanzaErrorInterno() throws Exception {
        service.init();
        Path subdirectorio = tempDir.resolve("carpeta");
        Files.createDirectory(subdirectorio);
        Files.write(subdirectorio.resolve("interno.txt"), "x".getBytes());

        assertThrows(StorageInternal.class, () -> service.delete("carpeta"));
    }

    @Test
    void deleteAllBorraTodoElAlmacen() {
        service.init();
        service.store(fichero("foto.jpg", "contenido".getBytes()));

        service.deleteAll();

        assertFalse(Files.exists(tempDir), "deleteAll debe eliminar el directorio raiz");
    }
}
