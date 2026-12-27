package dev.joseluisgs.tiendaapidaw.rest.users.models;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests de la entidad User como UserDetails de Spring Security: isEnabled()
 * es lo que decide si el usuario puede entrar o no (borrado logico).
 */
class UserTest {

    @Test
    void isEnabledCuandoElUsuarioNoEstaBorrado() {
        User sinBorrar = User.builder().username("admin").isDeleted(false).build();

        assertTrue(sinBorrar.isEnabled());
    }

    @Test
    void isEnabledTambienCiertoCuandoElBorradoNoEstaInformado() {
        User sinInformar = User.builder().username("admin").build();

        assertTrue(sinInformar.isEnabled());
    }

    @Test
    void isDisabledCuandoElUsuarioEstaBorrado() {
        User borrado = User.builder().username("archivado").isDeleted(true).build();

        assertFalse(borrado.isEnabled());
    }
}
