package dev.joseluisgs.tiendaapidaw.rest.auth.services;

import dev.joseluisgs.tiendaapidaw.rest.auth.dto.JwtAuthResponse;
import dev.joseluisgs.tiendaapidaw.rest.auth.dto.UserSignInRequest;
import dev.joseluisgs.tiendaapidaw.rest.auth.dto.UserSignUpRequest;
import dev.joseluisgs.tiendaapidaw.rest.auth.exceptions.AuthSingInInvalid;
import dev.joseluisgs.tiendaapidaw.rest.auth.exceptions.UserDiferentePasswords;
import dev.joseluisgs.tiendaapidaw.rest.auth.services.authentication.AuthenticationServiceImpl;
import dev.joseluisgs.tiendaapidaw.rest.auth.services.jwt.JwtService;
import dev.joseluisgs.tiendaapidaw.rest.users.dto.UserRequest;
import dev.joseluisgs.tiendaapidaw.rest.users.exceptions.UserNameOrEmailExists;
import dev.joseluisgs.tiendaapidaw.rest.users.models.Role;
import dev.joseluisgs.tiendaapidaw.rest.users.models.User;
import dev.joseluisgs.tiendaapidaw.rest.users.repositories.UsersRepository;
import dev.joseluisgs.tiendaapidaw.rest.users.services.UsersService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * D24b — el registro delega en {@code UsersService} (cifrado, unicidad y caché viven
 * ahí); la autenticación solo valida la confirmación, fija el rol y emite el JWT.
 */
@ExtendWith(MockitoExtension.class)
public class AuthenticationServiceImplTest {

    @Mock
    private UsersService usersService;

    @Mock
    private UsersRepository usersRepository;

    @Mock
    private JwtService jwtService;

    @Mock
    private AuthenticationManager authenticationManager;

    @InjectMocks
    private AuthenticationServiceImpl authenticationService;

    private UserSignUpRequest signUpRequest(String password, String comprobacion) {
        UserSignUpRequest request = new UserSignUpRequest();
        request.setUsername("testuser");
        request.setPassword(password);
        request.setPasswordComprobacion(comprobacion);
        request.setEmail("test@example.com");
        request.setNombre("Test");
        request.setApellidos("User");
        return request;
    }

    @Test
    public void testSignUp_WhenPasswordsMatch_ShouldReturnToken() {
        UserSignUpRequest request = signUpRequest("password", "password");
        User userStored = new User();
        when(usersRepository.findByUsername("testuser")).thenReturn(Optional.of(userStored));
        when(jwtService.generateToken(userStored)).thenReturn("test_token");

        JwtAuthResponse response = authenticationService.signUp(request);

        // Capturamos lo que se delega en el dominio users
        ArgumentCaptor<UserRequest> captor = ArgumentCaptor.forClass(UserRequest.class);
        verify(usersService, times(1)).save(captor.capture());

        assertAll("Sign Up",
                () -> assertNotNull(response),
                () -> assertEquals("test_token", response.getToken()),
                () -> verify(jwtService, times(1)).generateToken(userStored),
                // El registro decide el rol: siempre USER
                () -> assertTrue(captor.getValue().getRoles().contains(Role.USER),
                        "el registro tiene que dar rol USER"),
                () -> assertEquals("testuser", captor.getValue().getUsername())
        );
    }

    @Test
    public void testSignUp_WhenPasswordsDoNotMatch_ShouldThrowException() {
        UserSignUpRequest request = signUpRequest("password1", "password2");

        assertThrows(UserDiferentePasswords.class, () -> authenticationService.signUp(request));
    }

    @Test
    public void testSignUp_WhenUsernameOrEmailAlreadyExist_ShouldThrowException() {
        UserSignUpRequest request = signUpRequest("password", "password");
        // D57: la única excepción de duplicado es UserNameOrEmailExists (409), que la
        // lanza el dominio users; antes auth tenía su propia gemela
        when(usersService.save(any(UserRequest.class)))
                .thenThrow(new UserNameOrEmailExists("Ya existe un usuario con ese username o email"));

        assertThrows(UserNameOrEmailExists.class, () -> authenticationService.signUp(request));
    }

    @Test
    public void testSignIn_WhenValidCredentials_ShouldReturnToken() {
        UserSignInRequest request = new UserSignInRequest();
        request.setUsername("testuser");
        request.setPassword("password");

        User user = new User();
        when(usersRepository.findByUsername("testuser")).thenReturn(Optional.of(user));
        when(jwtService.generateToken(user)).thenReturn("test_token");

        JwtAuthResponse response = authenticationService.signIn(request);

        assertAll("Sign In",
                () -> assertNotNull(response),
                () -> assertEquals("test_token", response.getToken()),
                () -> verify(authenticationManager, times(1))
                        .authenticate(any(UsernamePasswordAuthenticationToken.class)),
                () -> verify(usersRepository, times(1)).findByUsername("testuser"),
                () -> verify(jwtService, times(1)).generateToken(user)
        );
    }

    @Test
    public void testSignIn_WhenInvalidCredentials_ShouldThrowException() {
        UserSignInRequest request = new UserSignInRequest();
        request.setUsername("testuser");
        request.setPassword("password");

        when(usersRepository.findByUsername("testuser")).thenReturn(Optional.empty());

        assertThrows(AuthSingInInvalid.class, () -> authenticationService.signIn(request));
    }
}
