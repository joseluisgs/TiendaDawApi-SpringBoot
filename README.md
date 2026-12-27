# TiendaDawApi · Spring Boot

[![Java](https://img.shields.io/badge/Java-25-orange)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-brightgreen)](https://spring.io/projects/spring-boot)
[![Gradle](https://img.shields.io/badge/Gradle-9.9.4-blue)](https://gradle.org/)
[![CI](https://github.com/joseluisgs/TiendaDawApi-SpringBoot/actions/workflows/ci.yml/badge.svg)](https://github.com/joseluisgs/TiendaDawApi-SpringBoot/actions/workflows/ci.yml)
[![License: CC BY-NC-SA 4.0](https://img.shields.io/badge/License-CC%20BY--NC--SA%204.0-lightgrey)](https://joseluisgs.dev/docs/license/)

![](images/banner.jpg)

## 📝 Descripción

API REST + página web de una **tienda de productos**, hecha como muestra de lo visto en clase siguiendo el
[repositorio del tema](https://github.com/joseluisgs/DesarrolloWebEntornosServidor-05-2026-2027).

- Hay **productos** con sus atributos, y todos pertenecen a una **categoría**.
- Hay **usuarios** en el sistema, con rol `USER` o `ADMIN`.
- Los usuarios hacen **pedidos**; un pedido está formado por **líneas de pedido**, y cada línea referencia un producto.
- El cliente y su dirección se guardan **embebidos** en el pedido.

Se publica como **API versionada bajo `/v1`**, con **GraphQL**, **WebSocket** para notificaciones y una **web Thymeleaf**
con su propio login por sesión.

## 📑 Tabla de Contenidos

- [📝 Descripción](#-descripción)
- [✨ Características](#-características)
- [🏗 Arquitectura](#-arquitectura)
- [🛠 Tecnologías](#-tecnologías)
- [🚀 Inicio Rápido](#-inicio-rápido)
  - [Desarrollo Local](#desarrollo-local)
  - [Desarrollo en Producción con Docker](#desarrollo-en-producción-con-docker)
- [🧪 Estrategia de Testing](#-estrategia-de-testing)
  - [Ejecución de Tests](#ejecución-de-tests)
  - [Tests E2E con Automation](#tests-e2e-con-automation)
- [📐 Versionado de la API](#-versionado-de-la-api)
- [📋 Endpoints](#-endpoints)
- [📚 Documentación](#-documentación)
- [🧑 Autor](#-autor)
- [⚖️ Licencia de uso](#️-licencia-de-uso)

## ✨ Características

- **API REST versionada** (`/v1/...`) con errores en **ProblemDetail** (RFC 9457) y validación con mapa `errors`.
- **Seguridad JWT**: firma y expiración verificadas, roles `USER`/`ADMIN`, rate limiting en el login y CSRF solo en la web.
- **GraphQL** (`/graphql`) y **WebSocket** (`/ws/v1/productos`) para notificaciones en tiempo real.
- **Arquitectura híbrida de datos**:
  - BB.DD **relacional** (PostgreSQL/H2): Roles, Usuarios, Categorías y Productos.
  - BB.DD **NoSQL** (MongoDB): Pedidos y líneas de pedido (con cliente y dirección embebidos).
  - **Redis** para caché en producción (en dev, caché en memoria).
- **UUID vs autoincremental**: Categorías con `UUID`, Productos/Usuarios con id autoincremental, Pedidos con `ObjectId` de Mongo.
- **Almacenamiento de imágenes** de productos en disco (`/v1/storage/...`).
- **Web Thymeleaf** con login por sesión y plantillas para el catálogo.
- **Documentación Swagger** de toda la API versionada.
- **Perfiles**: `dev` (H2 + caché en memoria, sin dependencias externas) y `prod` (PostgreSQL + MongoDB + Redis + SSL).
- **Despliegue en contenedores**: Dockerfile multietapa y compose con healthchecks.

## 🏗 Arquitectura

El proyecto se organiza por paquetes con el **dominio en el centro** y el cruce transversal (seguridad, errores, caché, CORS...) confiado a la capa de configuración. Todo lo expuesto va bajo `/v1` y los errores salen siempre en el mismo formato.

| Principio | Implementación |
|---|---|
| **API versionada** | Todo bajo `/v1`, controlado por `ApiVersion` en tiempo de arranque |
| **Errores uniformes** | `GlobalExceptionHandler` → ProblemDetail (RFC 9457) en toda la API |
| **Seguridad** | JWT verificado en filtro, roles `USER`/`ADMIN`, rate limit en login y CSRF solo en la web |
| **Multi-base de datos** | PostgreSQL/H2 (maestros), MongoDB (pedidos embebidos), Redis (caché), Cassandra (serie histórica) |
| **Caché por perfiles** | Redis con TTL por servicio en `prod`; caché en memoria en `dev` |
| **Secretos fuera del código** | Variables de entorno; en `prod` son obligatorios y la app no arranca sin ellas |

```mermaid
graph TB
    subgraph EXT["🌐 Puntos de entrada"]
        REST["REST API<br/>/v1/**"]
        GQL["GraphQL<br/>/graphql"]
        WS["WebSocket<br/>/ws/v1/productos"]
        WEB["Web Thymeleaf<br/>login por sesión"]
        SMTP["Mail SMTP<br/>avisos de pedidos"]
        ACT["Actuator<br/>health · info"]
    end

    subgraph CFG["⚙️ Configuración y seguridad (config/)"]
        SEC["SecurityConfig<br/>JWT · roles · CSRF en web"]
        FILT["JwtAuthenticationFilter"]
        RL["Rate limit en login"]
        ERR["GlobalExceptionHandler<br/>ProblemDetail"]
        VER["ApiVersion<br/>/v1"]
        CORS["CORS"]
    end

    subgraph APP["📦 Dominio (rest/ · graphql/ · web/)"]
        SVC["Services<br/>auth · users · categorías<br/>productos · pedidos · estadísticas"]
        DOM["Models<br/>entidades JPA y documentos Mongo"]
        EXC["Exceptions<br/>NotFound · Conflict · Forbidden"]
        GQLC["Controladores GraphQL"]
        WSC["WebSocketHandler<br/>notificaciones"]
    end

    subgraph INFRA["🔌 Infraestructura (config/ · utils/)"]
        JPA["JPA / Hibernate"]
        MONGO_D["Driver MongoDB"]
        CACHE["Caché<br/>Redis en prod · memoria en dev"]
        CASS["Cassandra<br/>serie histórica"]
        FS["FileStorage<br/>imágenes"]
    end

    subgraph DATA["💾 Almacenes"]
        PG[("PostgreSQL / H2<br/>Users · Roles ·<br/>Categorías · Productos")]
        MDB[("MongoDB<br/>Pedidos con líneas<br/>y cliente embebidos")]
        RED[("Redis<br/>caché de lectura")]
        CDB[("Cassandra<br/>precios por hora")]
        DISK[("Filesystem<br/>/uploads")]
    end

    REST --> SEC
    GQL --> SEC
    WS --> SEC
    WEB --> SEC
    SMTP --> SEC
    ACT --> SEC

    SEC --> FILT
    SEC --> RL
    SEC --> CORS
    SEC --> ERR
    SEC --> VER

    FILT --> SVC
    SVC --> EXC
    SVC --> DOM
    GQLC --> SVC
    WSC --> SVC
    WEB --> SVC

    SVC --> JPA
    SVC --> MONGO_D
    SVC --> CACHE
    SVC --> CASS
    SVC --> FS

    JPA --> PG
    MONGO_D --> MDB
    CACHE --> RED
    CASS --> CDB
    FS --> DISK

    style REST fill:#3498db,color:#fff
    style GQL fill:#e74c3c,color:#fff
    style WS fill:#9b59b6,color:#fff
    style WEB fill:#16a085,color:#fff
    style SMTP fill:#8e44ad,color:#fff
    style ACT fill:#7f8c8d,color:#fff
    style SEC fill:#2980b9,color:#fff
    style ERR fill:#c0392b,color:#fff
    style SVC fill:#27ae60,color:#fff
    style DOM fill:#f39c12,color:#000
    style EXC fill:#e67e22,color:#fff
    style PG fill:#3366cc,color:#fff
    style MDB fill:#47a248,color:#fff
    style RED fill:#dc382d,color:#fff
    style CDB fill:#2c3e50,color:#fff
    style FS fill:#95a5a6,color:#fff
```

## 🛠 Tecnologías

| Capa | Tecnología |
|---|---|
| Lenguaje | Java 25 |
| Framework | Spring Boot 4.2.1 (Web, Data JPA, Data MongoDB, Data Redis, Security, Validation, Thymeleaf, GraphQL, WebSocket, Mail, Actuator) |
| Build | Gradle 9.9.4 (wrapper) |
| BB.DD | PostgreSQL 16, H2 (dev), MongoDB 7, Redis 7 |
| Persistencia | Spring Data JPA/Hibernate 7, Spring Data MongoDB |
| Seguridad | Spring Security + JWT (auth0 java-jwt) |
| API docs | springdoc-openapi (Swagger UI) |
| Tests | JUnit 5, Mockito, MockMvc, Testcontainers, JaCoCo |
| E2E | Node 18+ nativo (`e2e/automation/test-runner.mjs`, sin npm) |
| Contenedores | Docker / Docker Compose |

## 🚀 Inicio Rápido

### Desarrollo Local

```powershell
# Clonar el repositorio
git clone <url-del-repositorio>
cd TiendaDawApi-SpringBoot

# Compilar y ejecutar los tests (no necesita Docker)
cd tienda-api-spring-boot
.\gradlew.bat build

# Arrancar la API en desarrollo (perfil dev: H2 + caché en memoria)
.\gradlew.bat bootRun
```

| Recurso | URL |
|---|---|
| API | `https://localhost:3000/v1/...` (SSL autofirmado en dev) |
| Swagger UI | `https://localhost:3000/swagger-ui/index.html` |
| GraphiQL | `https://localhost:3000/graphiql` |
| Health | `https://localhost:3000/actuator/health` · `/actuator/health/liveness` |
| Web Thymeleaf | `https://localhost:3000/productos` |

> Sin SSL (lo usa el automation): `SSL_ENABLED=false .\gradlew.bat bootRun` → `http://localhost:3000`.

**Cuentas de ejemplo** (semilla de `data.sql`, solo perfil `dev`):

| Usuario | Contraseña | Roles |
|---|---|---|
| `admin` | `Admin1` | `USER` + `ADMIN` |
| `user` | `User1` | `USER` |
| `test` | `Test1` | `USER` |
| `otro` | `Otro1` | `USER` |

### Desarrollo en Producción con Docker

```powershell
# Crear el .env de producción con tus variables (contraseñas, JWT_SECRET, SSL...)
copy .env.example .env
notepad .env            # edita contraseñas y configuración segura

# Construir y ejecutar todo (API + PostgreSQL + MongoDB + Redis)
docker compose up -d --build

# Ver logs de la API
docker logs -f tienda-api-rest

# Comprobar
curl -k https://localhost:3000/actuator/health

# Detener
docker compose down
# Detener y eliminar volúmenes
docker compose down -v
```

> **Obligatorio en `PERFIL=prod`**: `JWT_SECRET` (genera uno con `openssl rand -base64 64`). Sin él la aplicación **no arranca**.

## 🧪 Estrategia de Testing

### Ejecución de Tests

```powershell
# Unit + cobertura (JaCoCo) — no necesita Docker
.\gradlew.bat build

# Tests de integración REALES con Testcontainers (necesita Docker)
.\gradlew.bat integrationTest

# Cobertura
start build\reports\jacoco\html\index.html
```

- `test` ejecuta los unitarios y **excluye** los taggeados `integration`.
- `integrationTest` ejecuta los de integración con PostgreSQL, MongoDB y Redis en contenedor.
- Cobertura con JaCoCo y **puerta de calidad en CI**: `gradlew check` falla si baja del umbral
  fijado en `build.gradle.kts` (ahí está la fuente de verdad, no se duplica aquí).

### Tests E2E con Automation

```powershell
# Modo auto: si la API no está, la arranca él (gradlew bootRun) y la para al final
node e2e/automation/test-runner.mjs

# Modo externo: solo la suite, contra una API ya levantada
$env:BASE_URL="https://localhost:3000"; node e2e/automation/test-runner.mjs
```

- Node **18+ nativo**, sin `npm install`.
- Suite E2E automatizada: health, seguridad (401/403), auth, categorías, productos, pedidos, users, storage, estadísticas y GraphQL.
- Si falta MongoDB y hay Docker, levanta **solo** ese servicio y al final lo para **solo si lo ha levantado él**.
- Sale con **código 0** si todo OK y **1** si algo falla (listo para CI).
- Para las **tres suites** (automation + bruno + newman) con reset de datos
  entre ellas: `node e2e/run-all.mjs`. Es exactamente lo que ejecuta CI;
  el detalle de cada colección está en [`e2e/README.md`](e2e/README.md).

```
════════════════════════════════════════
 Total: N  ·  OK: N  ·  KO: 0
════════════════════════════════════════
```

## 📐 Versionado de la API

- **Todo lo que es API va bajo `/v1/...`**: auth, categorías, pedidos, productos, users y **storage**.
- La versión se define en **una sola property** (`api.version=${API_VERSION:v1}`) y se **valida al arranque**
  (patrón `v1`, `v2`...; se admite la barra inicial `/v1`). Un valor inválido **rompe el arranque** en vez de
  desviar rutas y autorizaciones.
- **Rutas excepcionales sin versión** (convención):
  - `/graphql` y `/graphiql` — convención de GraphQL.
  - `/productos/**` — web Thymeleaf (UI, no API).
  - `/actuator/**`, `/swagger-ui/**`, `/v3/api-docs/**` — infraestructura.
  - `/ws/v1/productos` — WebSocket **sí** lleva versión.
- **Cuándo se abre una `v2`**: cuando cambie un contrato de forma **no compatible** (rutas o campos eliminados/renombrados,
  estados de error distintos). Los cambios compatibles (añadir campos o endpoints nuevos) siguen en `v1`.

## 📋 Endpoints

> Todas las rutas de la API están bajo `/v1`. `AUTH` indica el mínimo: *público*, *usuario* (`USER`) o *administrador* (`ADMIN`).
> Los errores devuelven `application/problem+json` con `type`, `title`, `status` y `detail`.

### Auth

| Endpoint | URL | Verbo | AUTH | Descripción | Status | Otras salidas |
|---|---|---|---|---|---|---|
| Registra un usuario | `POST /v1/auth/signup` | POST | Público | Registra un nuevo usuario | 200 OK | 400 Bad Request, 409 Conflict |
| Inicia sesión | `POST /v1/auth/signin` | POST | Público | Devuelve el token JWT | 200 OK | 400 Bad Request, 401 Unauthorized, 429 Too Many Requests |

### Categorías

| Endpoint | URL | Verbo | AUTH | Descripción | Status | Otras salidas |
|---|---|---|---|---|---|---|
| Obtiene todas las categorías | `GET /v1/categorias` | GET | Usuario | Lista paginada con filtros | 200 OK | 401 Unauthorized, 403 Forbidden |
| Obtiene una categoría por su id | `GET /v1/categorias/{id}` | GET | Usuario | Obtiene una categoría por su UUID | 200 OK | 401 Unauthorized, 404 Not Found |
| Crea una categoría | `POST /v1/categorias` | POST | Administrador | Crea una nueva categoría | 201 Created | 400, 401, 403, 409 Conflict |
| Actualiza una categoría | `PUT /v1/categorias/{id}` | PUT | Administrador | Actualiza una categoría | 200 OK | 400, 401, 403, 404 |
| Actualiza parcial | `PATCH /v1/categorias/{id}` | PATCH | Administrador | Actualización parcial | 200 OK | 400, 401, 403, 404 |
| Elimina una categoría | `DELETE /v1/categorias/{id}` | DELETE | Administrador | Elimina una categoría | 204 No Content | 401, 403, 404 |

### Productos

| Endpoint | URL | Verbo | AUTH | Descripción | Status | Otras salidas |
|---|---|---|---|---|---|---|
| Obtiene todos los productos | `GET /v1/productos` | GET | Público | Lista paginada con filtros (`marca`, `categoria`, `precioMax`, `stockMin`...) | 200 OK | 400 Bad Request |
| Obtiene un producto por su id | `GET /v1/productos/{id}` | GET | Público | Obtiene un producto por su id | 200 OK | 404 Not Found |
| Crea un producto | `POST /v1/productos` | POST | Administrador | Crea un producto nuevo | 201 Created | 400, 401, 403 |
| Actualiza un producto | `PUT /v1/productos/{id}` | PUT | Administrador | Actualiza un producto | 200 OK | 400, 401, 403, 404 |
| Actualiza parcial | `PATCH /v1/productos/{id}` | PATCH | Administrador | Actualización parcial | 200 OK | 400, 401, 403, 404 |
| Actualiza la imagen | `PATCH /v1/productos/imagen/{id}` | PATCH | Administrador | Sube la imagen (multipart) | 200 OK | 400, 401, 403, 404 |
| Borra un producto | `DELETE /v1/productos/{id}` | DELETE | Administrador | Borra un producto | 204 No Content | 401, 403, 404 |

### Pedidos

| Endpoint | URL | Verbo | AUTH | Descripción | Status | Otras salidas |
|---|---|---|---|---|---|---|
| Obtiene todos los pedidos | `GET /v1/pedidos` | GET | Administrador | Lista paginada | 200 OK | 401, 403 |
| Obtiene un pedido por su id | `GET /v1/pedidos/{id}` | GET | Administrador | Obtiene un pedido por su `ObjectId` | 200 OK | 401, 403, 404 |
| Obtiene los pedidos de un usuario | `GET /v1/pedidos/usuario/{id}` | GET | Administrador | Lista paginada por usuario | 200 OK | 401, 403, 404 |
| Crea un pedido | `POST /v1/pedidos` | POST | Administrador | Crea un pedido con sus líneas | 201 Created | 400, 401, 403, 404 |
| Actualiza un pedido | `PUT /v1/pedidos/{id}` | PUT | Administrador | Actualiza un pedido | 200 OK | 400, 401, 403, 404 |
| Elimina un pedido | `DELETE /v1/pedidos/{id}` | DELETE | Administrador | Elimina un pedido | 204 No Content | 401, 403, 404 |

### Users

| Endpoint | URL | Verbo | AUTH | Descripción | Status | Otras salidas |
|---|---|---|---|---|---|---|
| Obtiene todos los usuarios | `GET /v1/users` | GET | Administrador | Lista paginada con filtros | 200 OK | 401, 403 |
| Obtiene un usuario por su id | `GET /v1/users/{id}` | GET | Administrador | Incluye sus pedidos | 200 OK | 401, 403, 404 |
| Crea un usuario | `POST /v1/users` | POST | Administrador | Crea un usuario | 201 Created | 400, 401, 403, 409 |
| Actualiza un usuario | `PUT /v1/users/{id}` | PUT | Administrador | Actualiza un usuario | 200 OK | 400, 401, 403, 404 |
| Borra un usuario | `DELETE /v1/users/{id}` | DELETE | Administrador | Borra un usuario | 204 No Content | 401, 403, 404 |
| Obtiene mi perfil | `GET /v1/users/me/profile` | GET | Usuario | Perfil del usuario autenticado | 200 OK | 401, 403 |
| Actualiza mi perfil | `PUT /v1/users/me/profile` | PUT | Usuario | Actualiza el perfil propio | 200 OK | 400, 401, 403 |
| Borra mi perfil | `DELETE /v1/users/me/profile` | DELETE | Usuario | Borra el perfil propio | 204 No Content | 401, 403 |
| Mis pedidos | `GET/POST /v1/users/me/pedidos` | GET/POST | Usuario | Lista y crea pedidos propios | 200/201 | 400, 401, 403, 404 |

### Storage

| Endpoint | URL | Verbo | AUTH | Descripción | Status | Otras salidas |
|---|---|---|---|---|---|---|
| Obtiene un fichero | `GET /v1/storage/{filename}` | GET | Público | Devuelve la imagen del producto | 200 OK | 404 Not Found |

### GraphQL

| Endpoint | URL | Verbo | AUTH | Descripción | Status |
|---|---|---|---|---|---|
| Query | `POST /graphql` | POST | Usuario | `productoById`, `categoriaById`, `categoriasByNombre`... | 200 OK / 401 |
| Playground | `GET /graphiql` | GET | Público | Habilitado en `dev`, **deshabilitado en `prod`** | 200 |

### Infraestructura

| Endpoint | URL | AUTH | Descripción |
|---|---|---|---|
| Health | `GET /actuator/health` · `/actuator/health/liveness` | Público | Estado del servicio (base del automation) |
| Info | `GET /actuator/info` | Público | Información de la aplicación |
| Swagger | `GET /swagger-ui/index.html` | Público | Documentación OpenAPI de `/v1/**` |

## 📚 Documentación

- **Postman**: [`e2e/postman/Tienda-SpringBoot.postman_collection.json`](e2e/postman/Tienda-SpringBoot.postman_collection.json) — colección con todas las rutas reales.
- **GraphQL**: [`graphql.md`](graphql.md) y cliente de ejemplo en [`extras/graphql-client-js`](extras/graphql-client-js).
- **WebSocket**: [`tienda-api-spring-boot/src/main/java/dev/joseluisgs/tiendaapidaw/websockets/README.md`](tienda-api-spring-boot/src/main/java/dev/joseluisgs/tiendaapidaw/websockets/README.md) y clientes de ejemplo en [`extras/websocket-client-js`](extras/websocket-client-js) (HTML) y [`extras/web-socket-client`](extras/web-socket-client) (Java).

## 🧑 Autor

Codificado con :sparkling_heart: por [José Luis González Sánchez](https://joseluisgs.dev)

[![Twitter](https://img.shields.io/twitter/follow/JoseLuisGS_?style=social)](https://x.com/JoseLuisGSDev)
[![GitHub](https://img.shields.io/github/followers/joseluisgs?style=social)](https://github.com/joseluisgs)
[![GitHub](https://img.shields.io/github/stars/joseluisgs?style=social)](https://github.com/joseluisgs)

### Contacto

<p>
  Cualquier cosa que necesites házmelo saber por si puedo ayudarte 💬.
</p>
<p>
    <a href="https://joseluisgs.dev/" target="_blank">
        <img loading="lazy" src="https://github.com/joseluisgs/joseluisgs/raw/master/images/social-icons/favicon.png" height="32">
    </a>&nbsp;
    <a href="https://github.com/joseluisgs" target="_blank">
        <img loading="lazy" src="https://github.com/joseluisgs/joseluisgs/raw/master/images/social-icons/github.svg" height="32">
    </a>&nbsp;
    <a href="https://www.linkedin.com/in/JoseLuisGSDev" target="_blank">
        <img loading="lazy" src="https://github.com/joseluisgs/joseluisgs/raw/master/images/social-icons/linkedin.png" height="32">
    </a>&nbsp;
    <a href="https://www.youtube.com/@joseluisgs" target="_blank">
        <img loading="lazy" src="https://github.com/joseluisgs/joseluisgs/raw/master/images/social-icons/youtube.png" height="32">
    </a>&nbsp;
    <a href="https://x.com/JoseLuisGSDev" target="_blank">
        <img loading="lazy" src="https://github.com/joseluisgs/joseluisgs/raw/master/images/social-icons/twitter.png" height="32">
    </a>&nbsp;
    <a href="https://www.instagram.com/joseluisgs.dev/" target="_blank">
        <img loading="lazy" src="https://github.com/joseluisgs/joseluisgs/raw/master/images/social-icons/instagram.png" height="32">
    </a>
</p>

## ⚖️ Licencia de uso

Este repositorio y todo su contenido está licenciado bajo licencia **Creative Commons**, si desea saber más, vea
la [LICENSE](https://joseluisgs.dev/docs/license/). Por favor si compartes, usas o modificas este proyecto cita a su
autor, y usa las mismas condiciones para su uso docente, formativo o educativo y no comercial.

<a rel="license" href="http://creativecommons.org/licenses/by-nc-sa/4.0/"><img alt="Licencia de Creative Commons" style="border-width:0" src="https://i.creativecommons.org/l/by-nc-sa/4.0/88x31.png" /></a><br /><span xmlns:dct="http://purl.org/dc/terms/" property="dct:title">
JoseLuisGS</span>
by <a xmlns:cc="http://creativecommons.org/ns#" href="https://joseluisgs.dev/" property="cc:attributionName" rel="cc:attributionURL">
José Luis González Sánchez</a> is licensed under
a <a rel="license" href="http://creativecommons.org/licenses/by-nc-sa/4.0/">Creative Commons
Reconocimiento-NoComercial-CompartirIgual 4.0 Internacional License</a>.<br />Creado a partir de la obra
en <a xmlns:dct="http://purl.org/dc/terms/" href="https://github.com/joseluisgs" rel="dct:source">https://github.com/joseluisgs</a>.
