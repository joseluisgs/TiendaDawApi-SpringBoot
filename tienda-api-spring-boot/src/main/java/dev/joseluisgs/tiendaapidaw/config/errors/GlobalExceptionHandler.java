package dev.joseluisgs.tiendaapidaw.config.errors;

import dev.joseluisgs.tiendaapidaw.rest.auth.exceptions.AuthException;
import dev.joseluisgs.tiendaapidaw.rest.categorias.exceptions.CategoriaException;
import dev.joseluisgs.tiendaapidaw.rest.pedidos.exceptions.PedidoException;
import dev.joseluisgs.tiendaapidaw.rest.productos.exceptions.ProductoException;
import dev.joseluisgs.tiendaapidaw.rest.storage.exceptions.StorageException;
import dev.joseluisgs.tiendaapidaw.rest.users.exceptions.UserException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * T29 — manejo único de errores de la API con ProblemDetail (RFC 9457).
 * <p>
 * Antes había 4 {@code handleValidationExceptions} duplicados (uno por controller) y el resto de
 * excepciones caían al handler por defecto de Boot, con un formato distinto según el endpoint.
 * <p>
 * Contrato de respuesta: {@code application/problem+json} con {@code type}, {@code title},
 * {@code status}, {@code detail} y, cuando aplica, {@code errors} (mapa campo → mensaje).
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    private static final String RFC_9110_400 = "https://tools.ietf.org/html/rfc9110#section-15.5.1";
    private static final String RFC_9110_401 = "https://tools.ietf.org/html/rfc9110#section-15.5.2";
    private static final String RFC_9110_403 = "https://tools.ietf.org/html/rfc9110#section-15.5.3";
    private static final String RFC_9110_404 = "https://tools.ietf.org/html/rfc9110#section-15.5.5";
    private static final String RFC_9110_409 = "https://tools.ietf.org/html/rfc9110#section-15.5.10";
    private static final String RFC_9110_500 = "https://tools.ietf.org/html/rfc9110#section-15.6.1";

    private final boolean produccion;

    public GlobalExceptionHandler(Environment environment) {
        this.produccion = Arrays.asList(environment.getActiveProfiles()).contains("prod");
    }

    // ------------------------------------------------------------ 400

    /**
     * Validación de campos: 400 con el mapa campo → mensaje en {@code errors}.
     * <p>
     * Se conserva el mapa de mensajes porque es el contrato que ya consumen los tests y el cliente.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail onValidacion(MethodArgumentNotValidException ex) {
        Map<String, String> errores = new LinkedHashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String campo = error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName();
            errores.put(campo, error.getDefaultMessage());
        });

        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "Bad Request",
                "La peticion no es valida", RFC_9110_400);
        problem.setProperty("errors", errores);
        return problem;
    }

    /**
     * Petición mal formada: JSON ilegible, tipo de parámetro incorrecto, parámetro ausente o
     * restricción de validación incumplida.
     */
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class,
            ConstraintViolationException.class
    })
    public ProblemDetail onPeticionInvalida(Exception ex) {
        log.debug("Peticion invalida: {}", ex.getMessage());
        return problem(HttpStatus.BAD_REQUEST, "Bad Request", mensajeSeguro(ex), RFC_9110_400);
    }

    // ------------------------------------------------------------ 401 / 403 / 404

    /**
     * Credenciales inválidas en el signin: BadCredentialsException /
     * UsernameNotFoundException. Sin este handler caían al 500 genérico (T47 del E2E).
     */
    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail onNoAutenticado(AuthenticationException ex) {
        log.debug("Autenticacion fallida: {}", ex.getMessage());
        return problem(HttpStatus.UNAUTHORIZED, "Unauthorized",
                "Usuario o contrasena incorrectos", RFC_9110_401);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail onSinPermisos(AccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden",
                "No tienes permisos para este recurso", RFC_9110_403);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail onRecursoInexistente(NoResourceFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Not Found",
                "El recurso solicitado no existe", RFC_9110_404);
    }

    // ------------------------------------------------------------ Excepciones propias

    /**
     * Todas las excepciones de dominio del proyecto (auth, categorias, pedidos, productos,
     * storage, users). El estado se lee de la anotación {@code @ResponseStatus} de cada una,
     * así no hay que repetir un handler por excepción.
     */
    @ExceptionHandler({
            AuthException.class,
            CategoriaException.class,
            PedidoException.class,
            ProductoException.class,
            StorageException.class,
            UserException.class
    })
    public ProblemDetail onExcepcionDeDominio(RuntimeException ex) {
        HttpStatus estado = estadoDeLaAnotacion(ex, HttpStatus.INTERNAL_SERVER_ERROR);
        if (estado.is5xxServerError()) {
            log.error("Excepcion de dominio sin estado: {}", ex.getMessage(), ex);
        } else {
            log.warn("{}: {}", estado, ex.getMessage());
        }
        return problem(estado, tituloDe(estado), mensajeSeguro(ex), tipoDe(estado));
    }

    /** Excepciones lanzadas con {@code ResponseStatusException} (storage, subida de imagen). */
    @ExceptionHandler(ErrorResponseException.class)
    public ProblemDetail onResponseStatus(ErrorResponseException ex) {
        HttpStatus estado = HttpStatus.valueOf(ex.getStatusCode().value());
        String detalle = ex instanceof ResponseStatusException rse && rse.getReason() != null
                ? rse.getReason()
                : "Error en la peticion";
        return problem(estado, tituloDe(estado), detalle, tipoDe(estado));
    }

    // ------------------------------------------------------------ 500

    /**
     * Cualquier otro error: 500 con mensaje enmascarado en producción (no se filtra la traza).
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail onUnexpected(Exception ex) {
        log.error("Error no controlado: {}", ex.getMessage(), ex);
        String detalle = produccion
                ? "Error interno del servidor"
                : (ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", detalle, RFC_9110_500);
    }

    // ------------------------------------------------------------ Utilidades

    private ProblemDetail problem(HttpStatus status, String title, String detail, String type) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(type));
        problem.setTitle(title);
        return problem;
    }

    private HttpStatus estadoDeLaAnotacion(Throwable ex, HttpStatus porDefecto) {
        // AnnotatedElementUtils resuelve el @AliasFor entre value() y code(); con la reflexión
        // cruda getAnnotation().code() devolvería el valor por defecto (500) si solo se puso value.
        ResponseStatus anotacion = AnnotatedElementUtils.findMergedAnnotation(ex.getClass(), ResponseStatus.class);
        return anotacion != null ? anotacion.code() : porDefecto;
    }

    private String tituloDe(HttpStatus status) {
        return switch (status.value()) {
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 409 -> "Conflict";
            case 429 -> "Too Many Requests";
            case 500 -> "Internal Server Error";
            default -> status.getReasonPhrase();
        };
    }

    private String tipoDe(HttpStatus status) {
        return switch (status.value()) {
            case 400 -> RFC_9110_400;
            case 401 -> RFC_9110_401;
            case 403 -> RFC_9110_403;
            case 404 -> RFC_9110_404;
            case 409 -> RFC_9110_409;
            default -> RFC_9110_500;
        };
    }

    /**
     * En producción no se filtra el mensaje interno de cualquier excepción; en dev se muestra
     * para depurar.
     */
    private String mensajeSeguro(Throwable ex) {
        if (!produccion && ex.getMessage() != null) {
            return ex.getMessage();
        }
        return switch (ex.getClass().getSimpleName()) {
            case "HttpMessageNotReadableException" -> "Cuerpo de la peticion ilegible o mal formado";
            case "MethodArgumentTypeMismatchException" -> "Tipo de parametro incorrecto";
            case "MissingServletRequestParameterException" -> "Falta un parametro obligatorio";
            case "ConstraintViolationException" -> "Restriccion de validacion incumplida";
            default -> "Error en la peticion";
        };
    }
}
