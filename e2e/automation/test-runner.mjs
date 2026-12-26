#!/usr/bin/env node
/**
 * Automation E2E — TiendaDawApi Spring Boot
 *
 * Node nativo, SIN npm install. Modelo: TiendaDawApi-NetCore/TiendaApi.Tests.E2E/Automation.
 *
 * Uso (desde la raíz del proyecto, TiendaDawApi-SpringBoot):
 *   node automation/test-runner.mjs
 *
 * Modos:
 *   - Auto (default): si la API ya responde en baseUrl, solo ejecuta la suite.
 *     Si no, la arranca con `gradlew bootRun` (perfil dev, SSL off) y la para
 *     al final. Si le falta MongoDB (lo usan los pedidos) y hay Docker, levanta
 *     SOLO ese servicio y al final lo para si lo ha levantado ÉL.
 *   - Externo: BASE_URL=https://localhost:3000 node automation/test-runner.mjs
 *     → solo la suite contra una API ya levantada (no se toca nada más).
 *
 * Diseño:
 *   - NO hace `docker compose down`: solo toca el servicio que ÉL haya arrancado.
 *   - Espera /actuator/health (y /actuator/health/liveness como alternativa).
 *   - Rate limit awareness: helper st() → falla CLARO si la API devuelve 429
 *     (el rate limit de /v1/auth/signin es 10 intentos/minuto por IP).
 *   - Credenciales seed (data.sql): admin/Admin1 (USER+ADMIN), user/User1 (USER).
 *   - Sale con código 0 si todo OK, 1 si algo falla (listo para CI).
 */

import { spawn, spawnSync } from "node:child_process";
import net from "node:net";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "..", "..");   // TiendaDawApi-SpringBoot (estamos en e2e/automation)
const API_DIR = path.join(ROOT, "tienda-api-spring-boot");

const CONFIG = {
  nombre: "TiendaDawApi Spring Boot · Automation E2E",
  baseUrl: (process.env.BASE_URL || "http://localhost:3000").replace(/\/$/, ""),
  healthPaths: ["/actuator/health", "/actuator/health/liveness"],
  dbCompose: path.join("tienda-api-spring-boot", "docker-compose-db.yaml"),
  mongoHost: process.env.MONGO_HOST || "localhost",
  mongoPort: Number(process.env.MONGO_PORT || 27017),
  // Semilla de data.sql (ver comentarios del propio data.sql)
  admin: { username: process.env.ADMIN_USER || "admin", password: process.env.ADMIN_PASS || "Admin1" },
  user: { username: process.env.USER_USER || "user", password: process.env.USER_PASS || "User1" },
};

// Si la API va por HTTPS (cert autofirmado de dev), Node lo rechazaría.
if (CONFIG.baseUrl.startsWith("https")) {
  process.env.NODE_TLS_REJECT_UNAUTHORIZED = "0";
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let exitCode = 0;
const log = (m) => console.log(m);
const logOk = (m) => console.log(`  ✅ ${m}`);
const logErr = (m) => console.error(`  ❌ ${m}`);

function run(cmd, opts = {}) {
  const res = spawnSync(cmd, { cwd: opts.cwd || API_DIR, encoding: "utf8", shell: true, ...opts });
  if (res.status !== 0) {
    throw new Error(`Fallo: ${cmd}\n${(res.stdout || "") + (res.stderr || "")}`.slice(0, 2000));
  }
  return res;
}

function dockerAvailable() {
  try {
    return spawnSync("docker", ["compose", "version"], { encoding: "utf8", shell: true }).status === 0;
  } catch {
    return false;
  }
}

function serviceRunning(nombre) {
  try {
    const res = spawnSync(
      `docker compose -f ${CONFIG.dbCompose} ps --status running --format "{{.Service}}"`,
      { cwd: ROOT, encoding: "utf8", shell: true }
    );
    return (res.stdout || "").split(/\r?\n/).includes(nombre);
  } catch {
    return false;
  }
}

function mongoResponde(timeoutMs = 1500) {
  return new Promise((resolve) => {
    const sock = net.connect({ host: CONFIG.mongoHost, port: CONFIG.mongoPort });
    const done = (ok) => { try { sock.destroy(); } catch { } resolve(ok); };
    sock.setTimeout(timeoutMs, () => done(false));
    sock.on("connect", () => done(true));
    sock.on("error", () => done(false));
  });
}

function killTree(pid) {
  if (!pid) return;
  try {
    spawnSync("taskkill", ["/pid", String(pid), "/T", "/F"], { shell: true });
  } catch {
    try { process.kill(pid); } catch { }
  }
}

function spawnApi() {
  // Windows usa el wrapper .bat; en Linux/macOS (CI) el ./gradlew
  const gradlew = process.platform === "win32" ? "gradlew.bat" : "./gradlew";
  const child = spawn(gradlew, ["bootRun", "--console=plain"], {
    cwd: API_DIR,
    env: {
      ...process.env,
      PERFIL: "dev",          // H2 en memoria + cache simple: no necesita Postgres ni Redis
      SSL_ENABLED: "false",   // T36: SSL conmutable para que el runner hable http://
      API_PORT: "3000",
      SPRING_OUTPUT_ANSI_ENABLED: "NEVER",
    },
    stdio: ["ignore", "pipe", "pipe"],
    shell: true,
  });
  child.stdout.on("data", (d) => process.stdout.write(`   [api] ${d}`));
  child.stderr.on("data", (d) => process.stderr.write(`   [api] ${d}`));
  return child;
}

async function fetchAny(url) {
  try {
    const ctrl = new AbortController();
    const t = setTimeout(() => ctrl.abort(), 3000);
    const res = await fetch(url, { signal: ctrl.signal });
    clearTimeout(t);
    return res;
  } catch {
    return null;
  }
}

async function waitForApi(timeoutMs = 180000) {
  const inicio = Date.now();
  while (Date.now() - inicio < timeoutMs) {
    // Hay que esperar a que el health devuelva 200: mientras corren los
    // ApplicationRunner (esquema de Cassandra...) readinessState está en
    // OUT_OF_SERVICE y el health sale 503 aunque la API ya responda.
    try {
      const ctrl = new AbortController();
      const t = setTimeout(() => ctrl.abort(), 2500);
      const res = await fetch(CONFIG.baseUrl + "/actuator/health", { signal: ctrl.signal });
      clearTimeout(t);
      if (res.status === 200) return true;
    } catch { /* aún no arranca */ }
    await sleep(1000);
  }
  return false;
}

async function req(method, urlPath, { body, headers = {}, token } = {}) {
  const h = { ...headers };
  const esForm = typeof FormData !== "undefined" && body instanceof FormData;
  if (body !== undefined && !esForm) h["Content-Type"] = h["Content-Type"] || "application/json";
  if (token) h.Authorization = `Bearer ${token}`;
  const res = await fetch(CONFIG.baseUrl + urlPath, {
    method,
    headers: h,
    body: body === undefined ? undefined : esForm ? body : typeof body === "string" ? body : JSON.stringify(body),
  });
  let text = "";
  try { text = await res.text(); } catch { }
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { }
  return { status: res.status, text, json, headers: res.headers };
}

const resultados = [];
async function test(nombre, fn) {
  try {
    await fn();
    resultados.push({ nombre, ok: true });
    logOk(nombre);
  } catch (e) {
    resultados.push({ nombre, ok: false, error: e.message });
    logErr(`${nombre} → ${e.message}`);
    exitCode = 1;
  }
}
function assert(c, m) { if (!c) throw new Error(m); }
function assertEq(a, e, m) {
  if (a !== e) throw new Error(`${m}: obtenido ${JSON.stringify(a)}, esperado ${JSON.stringify(e)}`);
}
function assertIn(a, lista, m) {
  if (!lista.includes(a)) throw new Error(`${m}: obtenido ${JSON.stringify(a)}, esperado uno de ${JSON.stringify(lista)}`);
}

// Rate limit awareness: el 429 NUNCA se acepta como OK.
function st(r) {
  assert(
    r.status !== 429,
    "Rate limit 429 alcanzado (signin: 10/min por IP). Espera ~1 min y relanza la suite."
  );
  return r.status;
}

async function runSuite() {
  const ts = Date.now();
  let adminToken = null;
  let userToken = null;
  let autoToken = null;
  let categoriaId = null;
  let productoId = null;
  let pedidoId = null;
  let userIdCreado = null;

  const nuevoUsuario = (pref) => ({
    nombre: "Automation",
    apellidos: `E2E ${pref}`,
    username: `auto_${pref}_${ts}`,
    email: `auto_${pref}_${ts}@test.com`,
    password: "Test1234!",
    passwordComprobacion: "Test1234!",
  });

  // ============================ HEALTH (T26) ============================
  await test("Health: GET /actuator/health → 200 con status", async () => {
    const r = await req("GET", "/actuator/health");
    assertEq(st(r), 200, "status");
    assert(r.json && typeof r.json === "object", "la respuesta no es JSON");
    assert(r.json.status !== undefined, "falta la propiedad status");
  });

  await test("Health: GET /actuator/health/liveness → 200 UP (sin dependencias)", async () => {
    const r = await req("GET", "/actuator/health/liveness");
    assertEq(st(r), 200, "status");
    assertEq(r.json?.status, "UP", "status");
  });

  await test("Info: GET /actuator/info → 200", async () => {
    const r = await req("GET", "/actuator/info");
    assertEq(st(r), 200, "status");
  });

  await test("Seguridad: /actuator/env sin token → 401 (solo health/info están abiertos)", async () => {
    const r = await req("GET", "/actuator/env");
    assertEq(st(r), 401, "status");
  });

  // ============================ SEGURIDAD (T22/T25) ============================
  await test("Seguridad: GET /v1/categorias sin token → 401 con ProblemDetail", async () => {
    const r = await req("GET", "/v1/categorias");
    assertEq(st(r), 401, "status");
    assert(String(r.headers.get("content-type")).includes("problem+json"),
      `content-type: ${r.headers.get("content-type")}`);
    assertEq(r.json?.status, 401, "problem.status");
    assert(r.json?.title, "falta title");
  });

  await test("Seguridad: GET /v1/productos sin token → 200 (catálogo público)", async () => {
    const r = await req("GET", "/v1/productos");
    assertEq(st(r), 200, "status");
  });

  await test("Seguridad: POST /v1/productos sin token → 401", async () => {
    const r = await req("POST", "/v1/productos", {
      body: { marca: "X", modelo: "Y", descripcion: "Z", precio: 1, categoria: "DEPORTES", stock: 1 },
    });
    assertEq(st(r), 401, "status");
  });

  await test("Seguridad: GET /v1/storage/fichero → sigue público (sin 401/403)", async () => {
    const r = await req("GET", "/v1/storage/no-existe.png");
    assert(![401, 403].includes(r.status), `GET /v1/storage/** tiene que ser público, ha devuelto ${r.status}`);
  });

  // ============================ AUTH ============================
  await test("Auth: POST signup nuevo → 200 con token", async () => {
    const r = await req("POST", "/v1/auth/signup", { body: nuevoUsuario(`n${ts}`) });
    assertEq(st(r), 200, "status");
    assert(r.json?.token, `falta token: ${r.text.slice(0, 160)}`);
    autoToken = r.json.token;
  });

  await test("Auth: POST signup duplicado → 409 Conflict", async () => {
    const r = await req("POST", "/v1/auth/signup", { body: nuevoUsuario(`n${ts}`) });
    assertEq(st(r), 409, "status");
    assertEq(r.json?.status, 409, "problem.status");
  });

  await test("Auth: POST signup sin campos → 400 con mapa de errores", async () => {
    const r = await req("POST", "/v1/auth/signup", {
      body: { username: "", email: "", password: "", passwordComprobacion: "" },
    });
    assertEq(st(r), 400, "status");
    assert(r.json?.errors && typeof r.json.errors === "object", "falta el mapa errors");
  });

  await test("Auth: POST signin admin → 200 con token", async () => {
    const r = await req("POST", "/v1/auth/signin", { body: CONFIG.admin });
    assertEq(st(r), 200, "status");
    assert(r.json?.token, `falta token: ${r.text.slice(0, 160)}`);
    adminToken = r.json.token;
  });

  await test("Auth: POST signin user → 200 con token", async () => {
    const r = await req("POST", "/v1/auth/signin", { body: CONFIG.user });
    assertEq(st(r), 200, "status");
    assert(r.json?.token, "falta token");
    userToken = r.json.token;
  });

  await test("Auth: POST signin password incorrecta → 401", async () => {
    const r = await req("POST", "/v1/auth/signin", {
      body: { username: CONFIG.admin.username, password: "WrongPass123" },
    });
    assertEq(st(r), 401, "status");
  });

  await test("Auth: POST signin usuario inexistente → 401", async () => {
    const r = await req("POST", "/v1/auth/signin", {
      body: { username: `nobody_${ts}`, password: "Password123!" },
    });
    assertEq(st(r), 401, "status");
  });

  await test("Auth: GET /v1/users/me/profile con token USER → 200", async () => {
    const r = await req("GET", "/v1/users/me/profile", { token: userToken });
    assertEq(st(r), 200, "status");
    assert(r.json?.username || r.json?.id, `respuesta inesperada: ${r.text.slice(0, 160)}`);
  });

  await test("Auth: rol USER no puede escribir en productos → 403 con ProblemDetail", async () => {
    const r = await req("POST", "/v1/productos", {
      token: userToken,
      body: { marca: "MarcaX", modelo: "ModeloX", descripcion: "Descripcion X", precio: 10, categoria: "DEPORTES", stock: 1 },
    });
    assertEq(st(r), 403, "status");
    assertEq(r.json?.status, 403, "problem.status");
  });

  // ============================ CATEGORÍAS ============================
  await test("Categorías: GET paged con token → 200 con items", async () => {
    const r = await req("GET", "/v1/categorias?page=0&size=2", { token: userToken });
    assertEq(st(r), 200, "status");
    assert(Array.isArray(r.json?.content), "content no es array");
    assert(typeof r.json?.totalElements === "number", "falta totalElements");
  });

  await test("Categorías: POST admin → 201 y guarda id", async () => {
    const r = await req("POST", "/v1/categorias", {
      token: adminToken,
      body: { nombre: `Auto Cat ${ts}`, isDeleted: false },
    });
    assertEq(st(r), 201, "status");
    categoriaId = r.json?.id;
    assert(categoriaId, "falta id");
  });

  await test("Categorías: POST nombre duplicado → 409 Conflict", async () => {
    const r = await req("POST", "/v1/categorias", {
      token: adminToken,
      body: { nombre: `Auto Cat ${ts}`, isDeleted: false },
    });
    assertEq(st(r), 409, "status");
  });

  await test("Categorías: POST nombre corto → 400 con errors.nombre", async () => {
    const r = await req("POST", "/v1/categorias", {
      token: adminToken,
      body: { nombre: "AB", isDeleted: false },
    });
    assertEq(st(r), 400, "status");
    assert(r.json?.errors?.nombre, `falta errors.nombre: ${r.text.slice(0, 160)}`);
  });

  await test("Categorías: GET /{id} → 200", async () => {
    const r = await req("GET", `/v1/categorias/${categoriaId}`, { token: userToken });
    assertEq(st(r), 200, "status");
    assertEq(r.json?.id, categoriaId, "id");
  });

  await test("Categorías: PUT /{id} admin → 200", async () => {
    const r = await req("PUT", `/v1/categorias/${categoriaId}`, {
      token: adminToken,
      body: { nombre: `Auto Cat ${ts} v2`, isDeleted: false },
    });
    assertEq(st(r), 200, "status");
    assert(String(r.json?.nombre).includes("v2"), "nombre no actualizado");
  });

  await test("Categorías: GET /{id} inexistente → 404 con ProblemDetail", async () => {
    const r = await req("GET", "/v1/categorias/00000000-0000-0000-0000-000000000001", { token: userToken });
    assertEq(st(r), 404, "status");
    assertEq(r.json?.status, 404, "problem.status");
  });

  await test("Categorías: DELETE /{id} admin → 204", async () => {
    const r = await req("DELETE", `/v1/categorias/${categoriaId}`, { token: adminToken });
    assertEq(st(r), 204, "status");
  });

  await test("Categorías: DELETE inexistente → 404", async () => {
    const r = await req("DELETE", "/v1/categorias/00000000-0000-0000-0000-000000000002", { token: adminToken });
    assertEq(st(r), 404, "status");
  });

  // ============================ PRODUCTOS ============================
  await test("Productos: GET paged → 200 con items", async () => {
    const r = await req("GET", "/v1/productos?page=0&size=2");
    assertEq(st(r), 200, "status");
    assert(Array.isArray(r.json?.content), "content no es array");
    assert(typeof r.json?.totalElements === "number", "falta totalElements");
  });

  await test("Productos: GET con filtros → 200", async () => {
    const r = await req("GET", "/v1/productos?precioMax=1000&page=0&size=5");
    assertEq(st(r), 200, "status");
    assert(r.json.content.every((p) => p.precio <= 1000), "filtro precioMax no aplicado");
  });

  await test("Productos: POST admin → 201 y guarda id", async () => {
    const r = await req("POST", "/v1/productos", {
      token: adminToken,
      body: {
        marca: `AutoBrand${ts}`,
        modelo: `Auto Model ${ts}`,
        descripcion: "Producto creado por el automation",
        precio: 19.99,
        stock: 10,
        categoria: "DEPORTES",
      },
    });
    assertEq(st(r), 201, "status");
    productoId = r.json?.id;
    assert(productoId !== undefined, "falta id");
  });

  await test("Productos: POST precio negativo → 400 con errors.precio", async () => {
    const r = await req("POST", "/v1/productos", {
      token: adminToken,
      body: {
        marca: "MalPrecio",
        modelo: "Modelo",
        descripcion: "Descripcion",
        precio: -5,
        stock: 1,
        categoria: "DEPORTES",
      },
    });
    assertEq(st(r), 400, "status");
    assert(r.json?.errors?.precio, `falta errors.precio: ${r.text.slice(0, 160)}`);
  });

  await test("Productos: GET /{id} → 200", async () => {
    const r = await req("GET", `/v1/productos/${productoId}`);
    assertEq(st(r), 200, "status");
    assertEq(r.json?.id, productoId, "id");
  });

  await test("Productos: GET /99999999 → 404 con ProblemDetail", async () => {
    const r = await req("GET", "/v1/productos/99999999");
    assertEq(st(r), 404, "status");
    assertEq(r.json?.status, 404, "problem.status");
  });

  await test("Productos: PUT /{id} admin → 200", async () => {
    const r = await req("PUT", `/v1/productos/${productoId}`, {
      token: adminToken,
      body: {
        marca: `AutoBrand${ts}`,
        modelo: `Auto Model ${ts} v2`,
        descripcion: "Actualizado por el automation",
        precio: 29.99,
        stock: 8,
        categoria: "DEPORTES",
      },
    });
    assertEq(st(r), 200, "status");
    assertEq(r.json?.precio, 29.99, "precio");
  });

  await test("Productos: PATCH /{id} (parcial) → 200", async () => {
    const r = await req("PATCH", `/v1/productos/${productoId}`, {
      token: adminToken,
      body: { stock: 5 },
    });
    assertEq(st(r), 200, "status");
    assertEq(r.json?.stock, 5, "stock");
  });

  await test("Productos: DELETE /{id} admin → 204", async () => {
    const r = await req("DELETE", `/v1/productos/${productoId}`, { token: adminToken });
    assertEq(st(r), 204, "status");
  });

  await test("Productos: DELETE inexistente → 404", async () => {
    const r = await req("DELETE", "/v1/productos/99999999", { token: adminToken });
    assertEq(st(r), 404, "status");
  });

  // ============================ PEDIDOS (ADMIN) ============================
  // Necesita MongoDB (los pedidos viven ahí): el runner lo comprueba en el arranque.
  await test("Pedidos: GET sin token → 401", async () => {
    const r = await req("GET", "/v1/pedidos");
    assertEq(st(r), 401, "status");
  });

  await test("Pedidos: GET paged admin → 200", async () => {
    const r = await req("GET", "/v1/pedidos?page=0&size=2", { token: adminToken });
    assertEq(st(r), 200, "status");
    assert(Array.isArray(r.json?.content), "content no es array");
  });

  await test("Pedidos: POST sin lineas → 400 (PedidoNotItems)", async () => {
    const r = await req("POST", "/v1/pedidos", { token: adminToken, body: { idUsuario: 1, lineasPedido: [] } });
    assertEq(st(r), 400, "status");
  });

  await test("Pedidos: POST admin → 201 y guarda id", async () => {
    // El precio de la línea tiene que cuadrar con el del producto (si no: 400)
    const prod = await req("GET", "/v1/productos/1");
    assertEq(st(prod), 200, "GET producto 1");
    const precio = prod.json.precio;
    const r = await req("POST", "/v1/pedidos", {
      token: adminToken,
      body: {
        idUsuario: 2,
        cliente: {
          nombreCompleto: "Cliente Automation",
          email: `pedido_${ts}@test.com`,
          telefono: "600000000",
          direccion: {
            calle: "Calle Automation",
            numero: "1",
            ciudad: "Madrid",
            provincia: "Madrid",
            pais: "Espana",
            codigoPostal: "28001",
          },
        },
        lineasPedido: [{ cantidad: 1, idProducto: 1, precioProducto: precio, total: precio }],
      },
    });
    assertEq(st(r), 201, "status");
    pedidoId = r.json?.id;
    assert(pedidoId, `falta id: ${r.text.slice(0, 200)}`);
  });

  await test("Pedidos: GET /{id} → 200", async () => {
    const r = await req("GET", `/v1/pedidos/${pedidoId}`, { token: adminToken });
    assertEq(st(r), 200, "status");
  });

  await test("Pedidos: GET /usuario/{id} → 200 con items", async () => {
    const r = await req("GET", "/v1/pedidos/usuario/2?page=0&size=5", { token: adminToken });
    assertEq(st(r), 200, "status");
    assert(Array.isArray(r.json?.content), "content no es array");
  });

  await test("Pedidos: DELETE /{id} admin → 204", async () => {
    const r = await req("DELETE", `/v1/pedidos/${pedidoId}`, { token: adminToken });
    assertEq(st(r), 204, "status");
  });

  // ============================ USERS (ADMIN) ============================
  await test("Users: GET sin token → 401", async () => {
    const r = await req("GET", "/v1/users");
    assertEq(st(r), 401, "status");
  });

  await test("Users: GET paged admin → 200", async () => {
    const r = await req("GET", "/v1/users?page=0&size=5", { token: adminToken });
    assertEq(st(r), 200, "status");
    assert(Array.isArray(r.json?.content), "content no es array");
  });

  await test("Users: POST admin → 201 y guarda id", async () => {
    const r = await req("POST", "/v1/users", {
      token: adminToken,
      body: {
        nombre: "Auto",
        apellidos: `User ${ts}`,
        username: `auto_user_${ts}`,
        email: `auto_user_${ts}@test.com`,
        password: "Test1234!",
      },
    });
    assertEq(st(r), 201, "status");
    userIdCreado = r.json?.id;
    assert(userIdCreado !== undefined, "falta id");
  });

  await test("Users: POST password corta → 400 con errors", async () => {
    const r = await req("POST", "/v1/users", {
      token: adminToken,
      body: {
        nombre: "Auto",
        apellidos: "Corto",
        username: `corto_${ts}`,
        email: `corto_${ts}@test.com`,
        password: "abc",
      },
    });
    assertEq(st(r), 400, "status");
    assert(r.json?.errors, "falta errors");
  });

  await test("Users: GET /{id} admin → 200", async () => {
    const r = await req("GET", `/v1/users/${userIdCreado}`, { token: adminToken });
    assertEq(st(r), 200, "status");
  });

  await test("Users: GET /99999999 → 404 con ProblemDetail", async () => {
    const r = await req("GET", "/v1/users/99999999", { token: adminToken });
    assertEq(st(r), 404, "status");
    assertEq(r.json?.status, 404, "problem.status");
  });

  await test("Users: DELETE /{id} admin → 204", async () => {
    const r = await req("DELETE", `/v1/users/${userIdCreado}`, { token: adminToken });
    assertEq(st(r), 204, "status");
  });

  await test("Users: PUT /me/profile con token USER → 200", async () => {
    const r = await req("PUT", "/v1/users/me/profile", {
      token: userToken,
      body: {
        nombre: "User",
        apellidos: "User User",
        username: CONFIG.user.username,
        email: "user@prueba.net",
        password: CONFIG.user.password,
      },
    });
    assertIn(st(r), [200, 204], "status");
  });

  // ============================ STORAGE (T42: ahora /v1/storage) ============================
  await test("Storage: GET /v1/storage/{fichero inexistente} → 404 con ProblemDetail", async () => {
    const r = await req("GET", "/v1/storage/no-existe-automation.png");
    assertEq(st(r), 404, "status");
    assertEq(r.json?.status, 404, "problem.status");
  });

  // ============================ ESTADÍSTICAS (T50) ============================
  await test("Estadísticas: GET sin token → 401 con ProblemDetail", async () => {
    const r = await req("GET", "/v1/estadisticas/resumen");
    assertEq(st(r), 401, "status");
    assertEq(r.json?.status, 401, "problem.status");
  });

  await test("Estadísticas: GET rol USER → 403 (cifras de negocio)", async () => {
    const r = await req("GET", "/v1/estadisticas/resumen", { token: userToken });
    assertEq(st(r), 403, "status");
    assertEq(r.json?.status, 403, "problem.status");
  });

  await test("Estadísticas: resumen admin → 200 con el shape completo", async () => {
    const r = await req("GET", "/v1/estadisticas/resumen", { token: adminToken });
    assertEq(st(r), 200, "status");
    const d = r.json;
    assert(d.periodo?.dias >= 1, `dias: ${d.periodo?.dias}`);
    assert(typeof d.ventas?.recaudacion === "number", "ventas.recaudacion");
    assert(d.ventas?.recaudacion >= 0, "la recaudación nunca es negativa");
    assert(typeof d.ventas?.ticketMedio === "number", "ventas.ticketMedio");
    assert(typeof d.productos === "number" && d.productos >= 0, "productos");
    assert(typeof d.categorias === "number", "categorias");
    assert(typeof d.usuarios === "number", "usuarios");
  });

  await test("Estadísticas: serie por día → 200 con periodos y totales coherentes", async () => {
    const r = await req("GET", "/v1/estadisticas/ventas?agrupar=dia", { token: adminToken });
    assertEq(st(r), 200, "status");
    assertEq(r.json?.agrupar, "dia", "agrupar");
    assert(Array.isArray(r.json?.series) && r.json.series.length >= 1, `series: ${r.json?.series?.length}`);
    assert(typeof r.json?.totales?.recaudacion === "number", "totales.recaudacion");
    const suma = r.json.series.reduce((a, p) => a + p.recaudacion, 0);
    assert(Math.abs(suma - r.json.totales.recaudacion) < 0.01,
      `la serie (${suma}) debe sumar los totales (${r.json.totales.recaudacion})`);
  });

  await test("Estadísticas: serie con agrupación inválida → 400", async () => {
    const r = await req("GET", "/v1/estadisticas/ventas?agrupar=trimestre", { token: adminToken });
    assertEq(st(r), 400, "status");
  });

  await test("Estadísticas: productos más vendidos → 200 y ranking ordenado", async () => {
    const r = await req("GET", "/v1/estadisticas/productos-mas-vendidos?orden=unidades&top=5", { token: adminToken });
    assertEq(st(r), 200, "status");
    assertEq(r.json?.orden, "unidades", "orden");
    assert(Array.isArray(r.json?.productos), "productos es array");
    for (let i = 1; i < r.json.productos.length; i++) {
      assert(r.json.productos[i - 1].unidades >= r.json.productos[i].unidades,
        `el puesto ${i - 1} debe tener más unidades que el ${i}`);
    }
  });

  await test("Estadísticas: categorías → 200 con el catálogo completo", async () => {
    const r = await req("GET", "/v1/estadisticas/categorias", { token: adminToken });
    assertEq(st(r), 200, "status");
    assert(Array.isArray(r.json?.categorias), "categorias es array");
    assert(r.json.categorias.length >= 3, `categorias: ${r.json.categorias.length}`);
  });

  await test("Estadísticas: inventario → 200 con valor y agotados", async () => {
    const r = await req("GET", "/v1/estadisticas/inventario?stockMax=5", { token: adminToken });
    assertEq(st(r), 200, "status");
    assertEq(r.json?.stockMax, 5, "stockMax");
    assert(typeof r.json?.valor === "number" && r.json.valor >= 0, "valor");
    assert(typeof r.json?.agotados === "number", "agotados");
    assert(typeof r.json?.bajoStock === "number", "bajoStock");
  });

  await test("Estadísticas: clientes → 200 con ranking", async () => {
    const r = await req("GET", "/v1/estadisticas/clientes?top=5", { token: adminToken });
    assertEq(st(r), 200, "status");
    assert(Array.isArray(r.json?.clientes), "clientes es array");
    for (let i = 1; i < r.json.clientes.length; i++) {
      assert(r.json.clientes[i - 1].gasto >= r.json.clientes[i].gasto,
        `el puesto ${i - 1} debe gastar más que el ${i}`);
    }
  });

  await test("Estadísticas: precios sin productoId → 400", async () => {
    const r = await req("GET", "/v1/estadisticas/precios", { token: adminToken });
    assertEq(st(r), 400, "status");
  });

  await test("Estadísticas: precios → 200 (o 503 si Cassandra no está, nunca 500)", async () => {
    // T49: el punto de precio solo se registra al crear o actualizar por API; en una
    // BD recién puesta a cero el producto 1 (de data.sql) todavía no tiene ninguno.
    const prod = await req("GET", "/v1/productos/1");
    assertEq(st(prod), 200, "GET producto 1");
    const upd = await req("PUT", "/v1/productos/1", {
      token: adminToken,
      body: {
        marca: prod.json.marca,
        modelo: prod.json.modelo,
        descripcion: prod.json.descripcion,
        precio: prod.json.precio,
        stock: prod.json.stock,
        categoria: prod.json.categoria,
      },
    });
    assertEq(st(upd), 200, "PUT producto 1 (registra el precio en Cassandra)");

    const r = await req("GET", "/v1/estadisticas/precios?productoId=1", { token: adminToken });
    assertIn(st(r), [200, 503], "status");
    if (r.status === 200) {
      assertEq(r.json?.productoId, 1, "productoId");
      assert(Array.isArray(r.json?.serie), "serie es array");
      assert(r.json.puntos >= 1, `puntos: ${r.json.puntos}`);
      assert(r.json.minimo <= r.json.maximo, "minimo <= maximo");
    } else {
      log(`   ⚠️ Cassandra no disponible: el histórico responde 503 (modo degradado)`);
    }
  });

  await test("Estadísticas: precios de un producto inexistente → 404", async () => {
    const r = await req("GET", "/v1/estadisticas/precios?productoId=99999999", { token: adminToken });
    assertEq(st(r), 404, "status");
  });

  // ============================ GRAPHQL ============================
  await test("GraphQL: POST /graphql con token → 200 con __typename", async () => {
    const r = await req("POST", "/graphql", {
      token: adminToken,
      body: { query: "{ __typename }" },
    });
    assertEq(st(r), 200, "status");
    assertEq(r.json?.data?.__typename, "Query", "__typename");
  });

  await test("GraphQL: POST /graphql sin token → 401", async () => {
    const r = await req("POST", "/graphql", { body: { query: "{ __typename }" } });
    assertEq(st(r), 401, "status");
  });

  await test("GraphQL: query de categorías → 200 con datos", async () => {
    const r = await req("POST", "/graphql", {
      token: adminToken,
      body: { query: "{ categoriasByNombre(nombre: \"COM\") { id nombre } }" },
    });
    assertEq(st(r), 200, "status");
    assert(Array.isArray(r.json?.data?.categoriasByNombre), "categoriasByNombre no es array");
  });
}

async function main() {
  console.log(`\n🧪 ${CONFIG.nombre}`);
  console.log(`   baseUrl: ${CONFIG.baseUrl}  (modo: ${process.env.BASE_URL ? "externo" : "auto"})\n`);

  let apiProc = null;
  let mongoLevantado = false;

  try {
    // ---------- Modo auto: ¿hace falta arrancar la API? ----------
    let responde = false;
    for (const p of CONFIG.healthPaths) {
      if (await fetchAny(CONFIG.baseUrl + p)) { responde = true; break; }
    }

    if (!responde) {
      if (!process.env.BASE_URL) {
        // ---------- T37: infra mínima que ÉL necesite y ÉL levante ----------
        if (!(await mongoResponde())) {
          if (dockerAvailable() && !serviceRunning("mongo-db")) {
            log("🐘 MongoDB no responde: levantando SOLO mongo-db con docker compose...");
            try {
              run(`docker compose -f ${CONFIG.dbCompose} up -d mongo-db`, { cwd: ROOT });
              mongoLevantado = true;
              for (let i = 0; i < 40 && !(await mongoResponde()); i++) await sleep(1500);
              if (await mongoResponde()) logOk("MongoDB listo");
              else logErr("MongoDB no ha respondido en 60s (la suite de pedidos fallará)");
            } catch (e) {
              logErr(`No se ha podido levantar MongoDB: ${e.message.split("\n")[0]}`);
            }
          } else {
            log("⚠️ MongoDB no responde y no hay Docker: los tests de pedidos fallarán");
          }
        }

        log("🚀 Arrancando la API con gradlew bootRun (perfil dev, SSL off)...");
        apiProc = spawnApi();
        const ok = await waitForApi(180000);
        if (!ok) throw new Error(`La API no ha respondido en 180s en ${CONFIG.baseUrl}`);
        logOk("API arriba");
      } else {
        throw new Error(`La API no responde en ${CONFIG.baseUrl} (modo externo: no la arranco yo)`);
      }
    } else {
      logOk("La API ya responde: solo se ejecuta la suite (modo externo implícito)");
    }

    // ---------- Suite ----------
    await runSuite();
  } catch (e) {
    logErr(e.message);
    exitCode = 1;
  } finally {
    // ---------- Limpieza: solo lo que ÉL haya arrancado ----------
    if (apiProc?.pid) {
      log(`\n🛑 Parando la API (pid ${apiProc.pid})...`);
      killTree(apiProc.pid);
    }
    if (mongoLevantado) {
      log("🛑 Parando mongo-db (lo he levantado yo)...");
      try { run(`docker compose -f ${CONFIG.dbCompose} stop mongo-db`, { cwd: ROOT }); } catch { }
    }
  }

  // ---------- Resumen ----------
  const ok = resultados.filter((r) => r.ok).length;
  const ko = resultados.filter((r) => !r.ok).length;
  console.log(`\n════════════════════════════════════════`);
  console.log(` Total: ${resultados.length}  ·  OK: ${ok}  ·  KO: ${ko}`);
  console.log(`════════════════════════════════════════`);
  if (ko > 0) {
    console.log("\nFallos:");
    resultados.filter((r) => !r.ok).forEach((r) => console.log(`  ❌ ${r.nombre}\n     ${r.error}`));
  }
  process.exit(exitCode);
}

await main();
