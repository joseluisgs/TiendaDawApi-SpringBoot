package dev.joseluisgs.tiendaapidaw.rest.auth.services.authentication;

import dev.joseluisgs.tiendaapidaw.rest.auth.dto.JwtAuthResponse;
import dev.joseluisgs.tiendaapidaw.rest.auth.dto.UserSignInRequest;
import dev.joseluisgs.tiendaapidaw.rest.auth.dto.UserSignUpRequest;
import dev.joseluisgs.tiendaapidaw.rest.auth.exceptions.AuthSingInInvalid;
import dev.joseluisgs.tiendaapidaw.rest.auth.exceptions.UserDiferentePasswords;
import dev.joseluisgs.tiendaapidaw.rest.auth.services.jwt.JwtService;
import dev.joseluisgs.tiendaapidaw.rest.users.dto.UserRequest;
import dev.joseluisgs.tiendaapidaw.rest.users.models.Role;
import dev.joseluisgs.tiendaapidaw.rest.users.repositories.UsersRepository;
import dev.joseluisgs.tiendaapidaw.rest.users.services.UsersService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;

import java.util.Set;

/**
 * Implementación de nuestro servicio de autenticación.
 * <p>
 * D24b — aquí solo vive lo auténtico: registro (validando la confirmación de contraseña
 * y forzando el rol USER), inicio de sesión y emisión del JWT. El <b>alta de usuarios</b>
 * se delega en {@link UsersService}, que es quien cifra la contraseña, aplica la regla de
 * unicidad y gestiona la caché (D54, D55, D57): una sola fuente de verdad.
 */
@Service
@Slf4j
public class AuthenticationServiceImpl implements AuthenticationService {

    private final UsersService usersService;
    private final UsersRepository usersRepository;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;

    @Autowired
    public AuthenticationServiceImpl(UsersService usersService, UsersRepository usersRepository,
                                     JwtService jwtService, AuthenticationManager authenticationManager) {
        this.usersService = usersService;
        this.usersRepository = usersRepository;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
    }

    /**
     * Registra un usuario
     *
     * @param request datos del usuario
     * @return Token de autenticación
     */
    @Override
    public JwtAuthResponse signUp(UserSignUpRequest request) {
        log.info("Creando usuario: {}", request);
        if (!request.getPassword().contentEquals(request.getPasswordComprobacion())) {
            throw new UserDiferentePasswords("Las contraseñas no coinciden");
        }

        // El rol lo decide el registro: siempre USER (los ADMIN se crean desde /v1/users)
        UserRequest usuario = UserRequest.builder()
                .nombre(request.getNombre())
                .apellidos(request.getApellidos())
                .username(request.getUsername())
                .email(request.getEmail())
                .password(request.getPassword())
                .roles(Set.of(Role.USER))
                .build();

        // Alta en el dominio users: cifrado, unicidad (409) y caché en un solo sitio
        usersService.save(usuario);

        // El JWT necesita el UserDetails (no el DTO de respuesta), así que se relee
        var user = usersRepository.findByUsername(request.getUsername())
                .orElseThrow(() -> new AuthSingInInvalid("Usuario creado pero no recuperable"));
        return JwtAuthResponse.builder().token(jwtService.generateToken(user)).build();
    }

    /**
     * Autentica un usuario
     *
     * @param request datos del usuario
     * @return Token de autenticación
     */
    @Override
    public JwtAuthResponse signIn(UserSignInRequest request) {
        log.info("Autenticando usuario: {}", request);
        // Autenticamos y devolvemos el token
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));
        var user = usersRepository.findByUsername(request.getUsername())
                .orElseThrow(() -> new AuthSingInInvalid("Usuario o contraseña incorrectos"));
        var jwt = jwtService.generateToken(user);
        return JwtAuthResponse.builder().token(jwt).build();
    }
}
