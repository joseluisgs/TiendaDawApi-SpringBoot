package dev.joseluisgs.tiendaapidaw.config.auth;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import static org.springframework.security.config.http.SessionCreationPolicy.STATELESS;

@Configuration
@EnableWebSecurity // Habilitamos la seguridad
@EnableMethodSecurity // Habilitamos la seguridad a nivel de método
public class SecurityConfig {
    // private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserDetailsService userService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Value("${api.version}")
    private String apiVersion;

    @Autowired
    public SecurityConfig(UserDetailsService userService, JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.userService = userService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Podemos decir que forzamos el uso de HTTPS, para algunas rutas de la API o todas
                // Requerimos HTTPS para todas las peticiones, pero ojo que devuelve 302 para los test
                // .requiresChannel(channel -> channel.anyRequest().requiresSecure())

                // T23: CSRF selectivo. La API es stateless con JWT (no aporta nada y rompería
                // las peticiones), pero la web Thymeleaf sí lo necesita.
                .csrf(csrf -> csrf.ignoringRequestMatchers(
                        "/" + apiVersion + "/**",
                        "/graphql/**",
                        "/storage/**",
                        "/ws/**",
                        "/error/**"))
                // Sesiones
                .sessionManagement(manager -> manager.sessionCreationPolicy(STATELESS))
                // T22: fuera el permitAll global de /v1/**. Se declara ruta a ruta.
                // Los roles (ADMIN/USER) los siguen poniendo @PreAuthorize en cada controlador:
                // esto es solo la primera línea de defensa.

                .authorizeHttpRequests(request -> request
                        .requestMatchers("/error/**").permitAll()
                        // Abrimos a Swagger -- Quitar en producción
                        .requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        // Recursos estáticos, imágenes y webjars
                        .requestMatchers("/static/**", "/images/**", "/webjars/**").permitAll()
                        // Web Thymeleaf: gestiona su propia sesión (ProductosWebController).
                        // Sus POST siguen protegidos por el controlador + CSRF (T23)
                        .requestMatchers("/productos/**").permitAll()
                        // Websockets para notificaciones
                        .requestMatchers("/ws/**").permitAll()
                        // Imágenes del storage: las necesitan el catálogo y la web sin token
                        .requestMatchers(HttpMethod.GET, "/storage/**").permitAll()
                        // Autenticación de la API: registro y acceso
                        .requestMatchers("/" + apiVersion + "/auth/**").permitAll()
                        // Catálogo público (solo lectura). La escritura es @PreAuthorize ADMIN
                        .requestMatchers(HttpMethod.GET,
                                "/" + apiVersion + "/productos",
                                "/" + apiVersion + "/productos/*").permitAll()
                        // Todo lo demás (resto de la API, GraphQL, subidas a storage) exige token.
                        // Sin token responde 403 vacío hoy; el 401/403 JSON es T25.
                        .anyRequest().authenticated())

                // Añadimos el filtro de autenticación
                .authenticationProvider(authenticationProvider()).addFilterBefore(
                        jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        // Devolvemos la configuración
        return http.build();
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