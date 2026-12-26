package dev.joseluisgs.tiendaapidaw.rest.auth.services.users;

import dev.joseluisgs.tiendaapidaw.rest.users.exceptions.UserNotFound;
import dev.joseluisgs.tiendaapidaw.rest.users.repositories.UsersRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

/**
 * D24b — el UserDetailsService del login lee del ÚNICO repositorio de usuarios.
 * <p>
 * Antes auth tenía su propio {@code AuthUsersRepository} sobre la MISMA tabla
 * {@code USUARIOS} (D55): dos fuentes de verdad para el mismo dato.
 */
@Service("userDetailsService")
public class AuthUsersServiceImpl implements AuthUsersService {

    private final UsersRepository usersRepository;

    @Autowired
    public AuthUsersServiceImpl(UsersRepository usersRepository) {
        this.usersRepository = usersRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UserNotFound {
        return usersRepository.findByUsername(username)
                .orElseThrow(() -> new UserNotFound("Usuario con username " + username + " no encontrado"));
    }
}
