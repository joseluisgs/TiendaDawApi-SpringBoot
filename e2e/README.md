# 🧪 E2E — TiendaDawApi Spring Boot

Tres suites contra la misma API, en este orden:

| # | Suite | Cómo se ejecuta | Carpeta |
|---|---|---|---|
| 1 | **automation** (Node nativo, sin npm) | `node e2e/automation/test-runner.mjs` | `e2e/automation/` |
| 2 | **bruno** (CLI) | `bruno run e2e/bruno --env local` (o `npx @usebruno/cli`) | `e2e/bruno/` |
| 3 | **postman** (newman) | `newman run ...` o `docker compose -f e2e/postman/docker-compose.yml run --rm newman` | `e2e/postman/` |

```powershell
# Las tres, en orden, con reset de base de datos ENTRE ellas
node e2e/run-all.mjs

# O solo una, contra una API ya levantada
$env:BASE_URL = "http://localhost:3000"
node e2e/automation/test-runner.mjs
```

### Resultado (esquema — los conteos los imprime cada suite al ejecutar)

```
════════════════════════════════════════
 ✅ automation         OK     todas las peticiones
 ✅ bruno              OK     todas las peticiones
 ✅ postman (newman)   OK     todas las peticiones · 0 fallos
════════════════════════════════════════   exit 0
un reset de datos antes de cada suite
```

> Las tres colecciones cubren la API de punta a punta (auth, CRUD, pedidos,
> storage, estadísticas y GraphQL).

## ⚠️ Por qué hay que reiniciar la BD entre suites

Las tres suites **crean y borran sus propios datos** (categorías, productos, usuarios con
nombres fijos). Si se encadenan contra la misma base:

- se reutilizan nombres únicos → `409 Conflict` donde toca `201`;
- los contadores de página (`totalElements`) ya no cuadran con las aserciones;
- una categoría borrada por la suite 1 hace fallar la suite 2.

Por eso `e2e/run-all.mjs` **resetea los datos antes de cada suite**:

1. **Si el stack de Docker Compose está levantado** → `docker compose down -v`
   (borra los **volúmenes**: la BD queda de fábrica) y vuelve a levantar solo las
   bases, esperando a que estén `healthy`.
2. **Si no** (modo auto: la API corre en perfil `dev` con **H2 en memoria**) →
   parar y arrancar la API **ya es** un reset completo.

En modo externo (`BASE_URL=...`) **no se resetea nada**: quien levante la API es
responsable de su estado.

## 📁 Contenido

```
e2e/
├── run-all.mjs              Orquestador: reset → suite → reset → suite...
├── automation/
│   └── test-runner.mjs      suite de automation; modo auto y externo (BASE_URL)
├── bruno/                   Colección Bruno
│   ├── bruno.json
│   ├── environments/local.bru
│   ├── 0 - SETUP/           health + limpieza de variables
│   ├── 1 - AUTHENTICATION/  signup, signin (admin/user), errores
│   ├── 2 - CATEGORIAS/      CRUD completo con rol USER y ADMIN
│   ├── 3 - PRODUCTOS/       CRUD, validación y permisos
│   ├── 4 - USUARIOS/        listado, perfil, 404
│   ├── 5 - STORAGE/         /v1/storage
│   ├── 6 - ESTADISTICAS/    401 sin token, resumen, inventario
│   ├── 7 - GRAPHQL/         con y sin token
│   └── 90 - TEARDOWN/       deja las variables limpias
└── postman/                 Colección para newman
    ├── Tienda-SpringBoot.postman_collection.json
    ├── Tienda-SpringBoot.postman_environment.json
    ├── docker-compose.yml   newman en postman/newman:alpine
    └── reports/             junit-report.xml y report.json
```

Las tres colecciones usan **las mismas rutas reales** (`/v1/...`, incluido
`/v1/storage`), las mismas credenciales de la semilla (`admin/Admin1`, `user/User1`)
y las mismas expectativas de estado (401/403 en ProblemDetail, 409 en duplicados,
400 con mapa `errors` en validación).

## 🧩 Requisitos

| Suite | Requisito |
|---|---|
| automation | Node 18+ (sin npm) |
| bruno | `bruno` CLI instalado (`npm i -g @usebruno/cli`) o red para `npx @usebruno/cli` |
| postman | `newman` instalado (`npm i -g newman`) o Docker |
| todas (modo auto) | JDK 25 + wrapper de Gradle; Docker solo si usas el compose |

Si una suite no se puede ejecutar (p. ej. sin el CLI de Bruno) sale como **SKIP** y
no cambia el código de salida: solo los fallos reales devuelven `1`.
