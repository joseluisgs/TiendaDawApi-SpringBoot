# 🧪 Suite Completa de Tests - TestContainers + H2

## 📊 Arquitectura de Testing

Este proyecto implementa una **estrategia híbrida de testing** que combina:

### ✅ Tests Rápidos (`gradlew test`)
- Usados para desarrollo local y CI rápido
- Base de datos en memoria H2 para PostgreSQL (perfil `dev`)
- Repositorios y servicios mockeados con Mockito
- **173 tests, 0 fallos**

### 🐳 Tests Robustos con TestContainers (`gradlew integrationTest`)
- PostgreSQL 16 real
- MongoDB 7 real
- Redis 7 real
- **18 tests, 0 fallos** (fuera de `test` por el tag `integration`)

### 🌐 Tests E2E (`node e2e/automation/test-runner.mjs`)
- **55 peticiones** contra la API real (la arranca el propio runner si hace falta)
- Node nativo, sin npm; modo auto y modo externo (`BASE_URL=`)

## 🗂️ Estructura de Tests

```
src/test/java/dev/joseluisgs/tiendaapidaw/
├── AbstractIntegrationTest.java                 # Base TestContainers + @Tag("integration")
├── integration/
│   ├── PedidosMongoIntegrationTest.java         ✅ 7 tests
│   └── database/
│       ├── ProductosPostgreSQLIntegrationTest.java  ✅ 5 tests
│       └── PedidosMongoDBIntegrationTest.java      ✅ 6 tests
├── config/                                      # Seguridad, errores, rate limit, versión
├── rest/                                        # Controllers, services, repositories
│   ├── productos/  ├── pedidos/  ├── categorias/
│   ├── auth/       └── users/
└── storage/                                     # StorageService y controller
```

## 🚀 Comandos de Ejecución

### Tests Rápidos (sin Docker)
```bash
./gradlew test
```
- ⚡ Ejecución rápida (~40 segundos)
- 💾 H2 en memoria y mocks
- 🔄 Ideal para desarrollo iterativo

### Tests de Integración (TestContainers, requiere Docker)
```bash
./gradlew integrationTest
```
- 🐳 Contenedores Docker reales (PostgreSQL, MongoDB y Redis)
- 🎯 Verificación en entornos reales (~1 minuto)

### Tests Específicos
```bash
# Solo los de PostgreSQL
./gradlew integrationTest --tests "*ProductosPostgreSQL*"

# Solo los de MongoDB
./gradlew integrationTest --tests "*PedidosMongo*"
```

### Todos los Tests + Cobertura
```bash
./gradlew clean check
```

### Suite E2E (API real)
```bash
# La arranca el propio runner si no está levantada
node ../e2e/automation/test-runner.mjs

# O contra una API ya levantada
BASE_URL=https://localhost:3000 node ../e2e/automation/test-runner.mjs
```

## 📋 Tests Implementados

### ✅ ProductosPostgreSQLIntegrationTest
**Base de Datos:** PostgreSQL (TestContainers)

**Tests:**
- ✅ Crear producto con categoría
- ✅ Buscar por UUID
- ✅ Actualizar producto
- ✅ Soft delete
- 🚫 UUID inválido (caso edge)

**Características:**
- Relaciones JPA (Producto ↔ Categoría)
- Auditoría (createdAt, updatedAt)
- Integridad referencial
- Transacciones

### ✅ PedidosMongoDBIntegrationTest
**Base de Datos:** MongoDB (TestContainers)

**Tests:**
- ✅ Crear pedido con ObjectId
- ✅ Calcular totales automáticamente
- ✅ Buscar por ObjectId
- ✅ Actualizar pedido con nuevas líneas
- ✅ Serialización ObjectId ↔ String JSON
- 🚫 ObjectId inválido (caso edge)

**Características:**
- Documentos embebidos (Cliente, Dirección, Líneas)
- Cálculos automáticos (total, totalItems)
- Serialización JSON de ObjectId
- Relaciones cross-database (ID Producto desde PostgreSQL)

## 📊 Configuración de Cobertura (Jacoco)

**Umbrales:**
- 📈 Líneas: **75%** mínimo
- 🌿 Ramas: **70%** mínimo

**Reportes Generados:**
- `build/reports/jacoco/html/index.html` (HTML)
- `build/reports/jacoco/test/jacocoTestReport.xml` (XML)
- `build/reports/jacoco/test/jacocoTestReport.csv` (CSV)

**Exclusiones:**
- Configuración: `**/config/**`
- DTOs: `**/dto/**`
- Excepciones: `**/exceptions/**`
- Aplicación principal: `**/*Application**`

## 🗄️ Arquitectura Multi-Database

### PostgreSQL (JPA)
- Productos
- Categorías
- Usuarios
- Roles

### MongoDB (Spring Data MongoDB)
- Pedidos
- Líneas de Pedido (embebidas)
- Clientes (embebidos)
- Direcciones (embebidas)

### Redis (Cache)
- Cache de productos
- Cache de categorías
- Sesiones

## 🐳 TestContainers Configuración

**PostgreSQL:**
```
postgres:16
Database: tienda_test
User: test_user
Password: test_pass
```

**MongoDB:**
```
mongo:7
Database: tienda_test
```

**Redis:**
```
redis:7-alpine
Port: 6379
```

> Los contenedores se arrancan **una sola vez por JVM** (bloque estático en
> `AbstractIntegrationTest`), no con `@Container`: si no, se paraban al terminar
> cada clase y los pools quedaban apuntando a contenedores muertos.

## 📚 Referencias

- **TestContainers:** https://www.testcontainers.org/
- **Spring Boot Testing:** https://docs.spring.io/spring-boot/docs/current/reference/html/features.html#features.testing
- **Jacoco:** https://www.jacoco.org/jacoco/

## 🎯 Próximos Tests a Implementar

Pendientes para completar la suite:

### Integration Tests
- [ ] `CrossDatabaseIntegrationTest` - Relaciones MongoDB ↔ PostgreSQL
- [ ] `CacheWithRedisIntegrationTest` - Redis caching real
- [ ] `AuthenticationFullIntegrationTest` - JWT + Security completo
- [ ] `SecurityContextIntegrationTest` - Autorización y roles
- [ ] `StorageFullIntegrationTest` - File handling

### Controller Integration Tests  
- [ ] `ProductosRestControllerIntegrationTest`
- [ ] `PedidosRestControllerIntegrationTest`
- [ ] `AuthRestControllerIntegrationTest`
- [ ] `UsersRestControllerIntegrationTest`

### Enhanced Unit Tests
- [ ] `ProductosServiceEnhancedTest` - Casos edge
- [ ] `PedidosServiceAdvancedTest` - Lógica compleja MongoDB
- [ ] `ValidationIntegrationTest` - Bean Validation

## ✅ Estado Actual

| Suite | Comando | Tests | Resultado |
|---|---|---|---|
| Unit + MockMvc | `gradlew test` | **173** | ✅ 0 fallos |
| Integración (TestContainers) | `gradlew integrationTest` | **18** | ✅ 0 fallos |
| E2E (API real) | `node ../e2e/automation/test-runner.mjs` | **55** | ✅ 0 fallos (exit 0) |
| **Total** | | **246** | ✅ |

**Cobertura (JaCoCo):** umbral actual en `check` → **50% líneas / 30% ramas** (objetivo final 75/70, sube en Fase 5).
