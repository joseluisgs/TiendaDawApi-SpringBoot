package dev.joseluisgs.tiendaapidaw.rest.users.services;


import dev.joseluisgs.tiendaapidaw.rest.pedidos.repositories.PedidosRepository;
import dev.joseluisgs.tiendaapidaw.rest.users.dto.UserInfoResponse;
import dev.joseluisgs.tiendaapidaw.rest.users.dto.UserRequest;
import dev.joseluisgs.tiendaapidaw.rest.users.dto.UserResponse;
import dev.joseluisgs.tiendaapidaw.rest.users.exceptions.UserNameOrEmailExists;
import dev.joseluisgs.tiendaapidaw.rest.users.exceptions.UserNotFound;
import dev.joseluisgs.tiendaapidaw.rest.users.mappers.UsersMapper;
import dev.joseluisgs.tiendaapidaw.rest.users.models.Role;
import dev.joseluisgs.tiendaapidaw.rest.users.models.User;
import dev.joseluisgs.tiendaapidaw.rest.users.repositories.UsersRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
@Slf4j
@CacheConfig(cacheNames = {"users"})
public class UsersServiceImpl implements UsersService {

    private final UsersRepository usersRepository;
    private final PedidosRepository pedidosRepository;
    private final UsersMapper usersMapper;
    // D24b: el cifrado de la contraseña vive AQUÍ, en el dominio del usuario
    private final PasswordEncoder passwordEncoder;

    public UsersServiceImpl(UsersRepository usersRepository, PedidosRepository pedidosRepository,
                            UsersMapper usersMapper, PasswordEncoder passwordEncoder) {
        this.usersRepository = usersRepository;
        this.pedidosRepository = pedidosRepository;
        this.usersMapper = usersMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Page<UserResponse> findAll(Optional<String> username, Optional<String> email, Optional<Boolean> isDeleted, Pageable pageable) {
        log.info("Buscando todos los usuarios con username: " + username + " y borrados: " + isDeleted);
        // Criterio de búsqueda por nombre
        Specification<User> specUsernameUser = (root, query, criteriaBuilder) ->
                username.map(m -> criteriaBuilder.like(criteriaBuilder.lower(root.get("username")), "%" + m.toLowerCase() + "%"))
                        .orElseGet(() -> criteriaBuilder.isTrue(criteriaBuilder.literal(true)));

        // Criterio de búsqueda por email
        Specification<User> specEmailUser = (root, query, criteriaBuilder) ->
                email.map(m -> criteriaBuilder.like(criteriaBuilder.lower(root.get("email")), "%" + m.toLowerCase() + "%"))
                        .orElseGet(() -> criteriaBuilder.isTrue(criteriaBuilder.literal(true)));

        // Criterio de búsqueda por borrado
        Specification<User> specIsDeleted = (root, query, criteriaBuilder) ->
                isDeleted.map(m -> criteriaBuilder.equal(root.get("isDeleted"), m))
                        .orElseGet(() -> criteriaBuilder.isTrue(criteriaBuilder.literal(true)));

        // Combinamos las especificaciones
        Specification<User> criterio = Specification.allOf(
                specUsernameUser,
                specEmailUser,
                specIsDeleted
        );

        // Debe devolver un Page, por eso usamos el findAll de JPA
        return usersRepository.findAll(criterio, pageable).map(usersMapper::toUserResponse);
    }

    @Override
    @Cacheable(key = "#id")
    public UserInfoResponse findById(Long id) {
        log.info("Buscando usuario por id: " + id);
        // Buscamos el usuario
        var user = usersRepository.findById(id).orElseThrow(() -> new UserNotFound(id));
        // Buscamos sus pedidos
        var pedidos = pedidosRepository.findPedidosIdsByIdUsuario(id).stream().map(p -> p.getId().toHexString()).toList();
        return usersMapper.toUserInfoResponse(user, pedidos);
    }

    @Override
    @CacheEvict(key = "#result.id")
    public UserResponse save(UserRequest userRequest) {
        log.info("Guardando usuario: " + userRequest);
        // D24b: la regla de unicidad de username/email vive SOLO aquí (antes la
        usersRepository.findByUsernameEqualsIgnoreCaseOrEmailEqualsIgnoreCase(userRequest.getUsername(), userRequest.getEmail())
                .ifPresent(u -> {
                    throw new UserNameOrEmailExists("Ya existe un usuario con ese username o email");
                });
        User usuario = usersMapper.toUser(userRequest);
        usuario.setPassword(cifrar(userRequest.getPassword(), null));
        if (usuario.getRoles() == null || usuario.getRoles().isEmpty()) {
            usuario.setRoles(Set.of(Role.USER));
        }
        if (usuario.getIsDeleted() == null) {
            usuario.setIsDeleted(false);
        }
        try {
            return usersMapper.toUserResponse(usersRepository.save(usuario));
        } catch (DataIntegrityViolationException ex) {
            // Si la restricción única de la BD gana la carrera, mismo error de dominio
            throw new UserNameOrEmailExists("Ya existe un usuario con ese username o email");
        }
    }

    @Override
    // findById guarda un UserInfoResponse → ClassCastException (500) al leerlo después.
    @CacheEvict(key = "#result.id")
    public UserResponse update(Long id, UserRequest userRequest) {
        log.info("Actualizando usuario: " + userRequest);
        User usuarioActual = usersRepository.findById(id).orElseThrow(() -> new UserNotFound(id));
        // No debe existir otro con el mismo username o email, y si existe soy yo mismo
        usersRepository.findByUsernameEqualsIgnoreCaseOrEmailEqualsIgnoreCase(userRequest.getUsername(), userRequest.getEmail())
                .ifPresent(u -> {
                    if (!u.getId().equals(id)) {
                        log.debug("Usuario repetido: id {} distinto del id {}", u.getId(), id);
                        throw new UserNameOrEmailExists("Ya existe un usuario con ese username o email");
                    }
                });
        User usuario = usersMapper.toUser(userRequest, id);
        usuario.setPassword(cifrar(userRequest.getPassword(), usuarioActual.getPassword()));
        // Si el usuario venía roto (null), se repara con USER / false
        if (usuario.getRoles() == null || usuario.getRoles().isEmpty()) {
            Set<Role> rolesActuales = usuarioActual.getRoles();
            usuario.setRoles(rolesActuales == null || rolesActuales.isEmpty()
                    ? Set.of(Role.USER)
                    : rolesActuales);
        }
        if (usuario.getIsDeleted() == null) {
            usuario.setIsDeleted(Boolean.TRUE.equals(usuarioActual.getIsDeleted()));
        }
        return usersMapper.toUserResponse(usersRepository.save(usuario));
    }

    private String cifrar(String password, String actual) {
        if (password == null || password.isBlank()) {
            return actual;
        }
        return passwordEncoder.encode(password);
    }

    @Override
    @Transactional
    @CacheEvict(key = "#id")
    public void deleteById(Long id) {
        log.info("Borrando usuario por id: " + id);
        User user = usersRepository.findById(id).orElseThrow(() -> new UserNotFound(id));
        //Hacemos el borrado fisico si no hay pedidos
        if (pedidosRepository.existsByIdUsuario(id)) {
            // Si no, lo marcamos como borrado lógico
            log.info("Borrado lógico de usuario por id: " + id);
            usersRepository.updateIsDeletedToTrueById(id);
        } else {
            // Si hay pedidos, lo borramos físicamente
            log.info("Borrado físico de usuario por id: " + id);
            usersRepository.delete(user);
        }
    }

    public List<User> findAllActiveUsers() {
        log.info("Buscando todos los usuarios activos");
        return usersRepository.findAllByIsDeletedFalse();
    }
}
