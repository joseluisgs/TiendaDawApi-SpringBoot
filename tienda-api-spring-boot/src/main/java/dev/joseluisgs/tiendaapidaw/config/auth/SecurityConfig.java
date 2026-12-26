package dev.joseluisgs.tiendaapidaw.config.auth;

import dev.joseluisgs.tiendaapidaw.config.version.ApiVersion;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.springframework.security.config.http.SessionCreationPolicy.STATELESS;

@Configuration
@EnableWebSecurity // Habilitamos la seguridad
@EnableMethodSecurity // Habilitamos la seguridad a nivel de método
public class SecurityConfig {
    // private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserDetailsService userService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ApiVersion apiVersion;

    @Autowired
    public SecurityConfig(UserDetailsService userService, JwtAuthenticationFilter jwtAuthenticationFilter,
                          ApiVersion apiVersion) {
        this.userService = userService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.apiVersion = apiVersion;
    }
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Podemos decir que forzamos el uso de HTTPS, para algunas rutas de la API o todas
                // Requerimos HTTPS para todas las peticiones, pero ojo que devuelve 302 para los test
                // .requiresChannel(channel -> channel.anyRequest().requiresSecure())

                // las peticiones), pero la web Thymeleaf sí lo necesita.
                .csrf(csrf -> csrf.ignoringRequestMatchers(
                        apiVersion.getPath() + "/**",
                        "/graphql/**",
                        apiVersion.getPath() + "/storage/**",
                        "/ws/**",
                        "/error/**"))
                // Sesiones
                .sessionManagement(manager -> manager.sessionCreationPolicy(STATELESS))
                // Los roles (ADMIN/USER) los siguen poniendo @PreAuthorize en cada controlador:
                // esto es solo la primera línea de defensa.

                .authorizeHttpRequests(request -> request
                        .requestMatchers("/error/**").permitAll()
                        // Abrimos a Swagger -- Quitar en producción
                        .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info")
                        .permitAll()
                        .requestMatchers("/graphiql", "/graphiql/**").permitAll()
                        // Recursos estáticos, imágenes y webjars
                        .requestMatchers("/static/**", "/images/**", "/webjars/**").permitAll()
                        // Web Thymeleaf: gestiona su propia sesión (ProductosWebController).
                        .requestMatchers("/productos/**").permitAll()
                        // Websockets para notificaciones
                        .requestMatchers("/ws/**").permitAll()
                        // Imágenes del storage: las necesitan el catálogo y la web sin token
                        .requestMatchers(HttpMethod.GET, apiVersion.getPath() + "/storage/**").permitAll()
                        // Autenticación de la API: registro y acceso
                        .requestMatchers(apiVersion.getPath() + "/auth/**").permitAll()
                        // Catálogo público (solo lectura). La escritura es @PreAuthorize ADMIN
                        .requestMatchers(HttpMethod.GET,
                                apiVersion.getPath() + "/productos",
                                apiVersion.getPath() + "/productos/*").permitAll()
                        // Todo lo demás (resto de la API, GraphQL, subidas a storage) exige token.
                        .anyRequest().authenticated())

                .exceptionHandling(handler -> handler
                        .authenticationEntryPoint(this::unauthorized)
                        .accessDeniedHandler(this::forbidden))

                // Añadimos el filtro de autenticación
                .authenticationProvider(authenticationProvider()).addFilterBefore(
                        jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        // Devolvemos la configuración
        return http.build();
    }

    private void unauthorized(HttpServletRequest request, HttpServletResponse response,
                              AuthenticationException authException) throws IOException {
        writeProblem(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized",
                "Falta el token de acceso o no es valido");
    }

    private void forbidden(HttpServletRequest request, HttpServletResponse response,
                           AccessDeniedException accessDeniedException) throws IOException {
        writeProblem(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                "No tienes permisos para este recurso");
    }

    private void writeProblem(HttpServletResponse response, int status, String title, String detail)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"https://tools.ietf.org/html/rfc7231#section-"
                + status + "\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"detail\":\"" + detail + "\"}");
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        // Spring Security 7: se eliminaron el constructor sin argumentos y setUserDetailsService()
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider(userService);
        authProvider.setPasswordEncoder(passwordEncoder());
        return authProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config)
            throws Exception {
        return config.getAuthenticationManager();
    }


}