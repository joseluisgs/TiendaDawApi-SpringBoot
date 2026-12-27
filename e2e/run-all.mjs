#!/usr/bin/env node
/**
 * Orquestador E2E — TiendaDawApi Spring Boot
 *
 * Ejecuta las TRES suites en orden y, **entre una y otra, reinicia la base de
 * datos**: si no, los datos que deja una suite dejan la siguiente inconsistente
 * (nombres únicos repetidos, contadores de página, categorías ya borradas...).
 * Mismo criterio que en los proyectos .NET de Tienda.
 *
 *   node e2e/run-all.mjs
 *
 * Orden y reset:
 *   1) automation (Node)      → reset → 2) bruno (CLI) → reset → 3) postman (newman)
 *
 * Reset de datos (elige el que corresponda):
 *   - Si el stack de Docker Compose está levantado: `docker compose down -v`
 *     (borra VOLÚMENES) y vuelve a levantar solo las bases → BD limpia de verdad.
 *   - Si no, la API corre en perfil `dev` con **H2 en memoria**: pararla y
 *     arrancarla ya es un reset completo de la base de datos.
 *
 * Modos:
 *   - Por defecto el orquestador gestiona la API (la arranca y la para).
 *   - BASE_URL=... → modo externo: solo se ejecutan las suites contra esa API
 *     (NO se resetea nada: es responsabilidad de quien levante la API).
 *
 * Exit code: 0 si todo lo ejecutado va bien (los SKIP no lo cambian), 1 si algo falla.
 */

import { spawn, spawnSync } from "node:child_process";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "..");            // TiendaDawApi-SpringBoot
const API_DIR = path.join(ROOT, "tienda-api-spring-boot");

const BASE_URL = (process.env.BASE_URL || "http://localhost:3000").replace(/\/$/, "");
const EXTERNO = Boolean(process.env.BASE_URL);

const log = (m) => console.log(m);
const ok = (m) => console.log(`  ✅ ${m}`);
const aviso = (m) => console.log(`  ⚠️ ${m}`);
const fallo = (m) => console.error(`  ❌ ${m}`);

let apiProceso = null;
let exitCode = 0;

function run(cmd, { cwd = ROOT, tolerar = false } = {}) {
  const res = spawnSync(cmd, { cwd, encoding: "utf8", shell: true });
  if (res.status !== 0) {
    const texto = ((res.stdout || "") + (res.stderr || "")).slice(0, 1500);
    if (tolerar) { aviso(`(tolerado) ${cmd.split("\n")[0]}`); return res; }
    throw new Error(`Fallo: ${cmd}\n${texto}`);
  }
  return res;
}

function disponible(cmd) {
  try {
    return spawnSync(`${cmd} --version`, { encoding: "utf8", shell: true }).status === 0
        || spawnSync(`${cmd} version`, { encoding: "utf8", shell: true }).status === 0;
  } catch {
    return false;
  }
}

function dockerAvailable() {
  try {
    return spawnSync("docker", ["compose", "version"], { encoding: "utf8", shell: true }).status === 0;
  } catch {
    return false;
  }
}

function dockerComposeArriba() {
  try {
    const res = spawnSync(`docker compose -f docker-compose.yaml ps -q`, {
      cwd: API_DIR, encoding: "utf8", shell: true,
    });
    return Boolean((res.stdout || "").trim());
  } catch {
    return false;
  }
}

function serviciosComposeEnMarcha() {
  try {
    const res = spawnSync(`docker compose -f docker-compose.yaml ps --services --status running`, {
      cwd: API_DIR, encoding: "utf8", shell: true,
    });
    return (res.stdout || "").split(/\r?\n/).map((s) => s.trim()).filter(Boolean);
  } catch {
    return [];
  }
}

function mongoResponde() {
  try {
    const res = spawnSync(
      process.platform === "win32"
        ? `powershell -NoProfile -Command "(Test-NetConnection -ComputerName localhost -Port 27017 -InformationLevel Quiet -WarningAction SilentlyContinue)"`
        : `sh -c "nc -z localhost 27017"`,
      { encoding: "utf8", shell: true });
    return /True|^\s*$/.test(res.stdout || "") && (res.stdout || "").trim() !== "False";
  } catch {
    return false;
  }
}

/**
 * Mata lo que esté escuchando en el puerto de la API: si quedó un bootRun de una
 * ejecución anterior, la suite se ejecutaría contra una API vieja con datos viejos.
 */
function pararApiEnPuerto(puerto) {
  try {
    if (process.platform === "win32") {
      spawnSync("powershell", ["-NoProfile", "-Command",
        `Get-NetTCPConnection -LocalPort ${puerto} -State Listen -ErrorAction SilentlyContinue | ` +
        `ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }`],
        { encoding: "utf8", shell: false });
    } else {
      // -sTCP:LISTEN es ESSENCIAL: sin el, lsof -i tambien devuelve las
      // conexiones ESTABLISHED hacia el puerto (los keep-alive del propio
      // orquestador) y nos matariamos a nosotros mismos con exit 137.
      spawnSync("sh", ["-c", `lsof -t -iTCP:${puerto} -sTCP:LISTEN | xargs -r kill -9`], { encoding: "utf8" });
    }
  } catch { /* no había nada escuchando */ }
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function fetchAny(url) {
  try {
    const ctrl = new AbortController();
    const t = setTimeout(() => ctrl.abort(), 2500);
    const res = await fetch(url, { signal: ctrl.signal });
    clearTimeout(t);
    return res;
  } catch {
    return null;
  }
}

async function esperarApi(timeoutMs = 180000) {
  // Hay que esperar a que /actuator/health devuelva 200: mientras corren los
  // ApplicationRunner (esquema de Cassandra, etc.) readinessState está en
  // OUT_OF_SERVICE y el health sale 503 aunque la API ya responda.
  const inicio = Date.now();
  while (Date.now() - inicio < timeoutMs) {
    try {
      const ctrl = new AbortController();
      const t = setTimeout(() => ctrl.abort(), 2500);
      const res = await fetch(BASE_URL + "/actuator/health", { signal: ctrl.signal });
      clearTimeout(t);
      if (res.status === 200) return true;
    } catch { /* aún no arranca */ }
    await sleep(1000);
  }
  return false;
}

// ---------------------------------------------------------------- API

function arrancarApi() {
  const gradlew = process.platform === "win32" ? "gradlew.bat" : "./gradlew";
  const child = spawn(gradlew, ["bootRun", "--console=plain"], {
    cwd: API_DIR,
    env: {
      ...process.env,
      PERFIL: "dev",
      SSL_ENABLED: "false",
      API_PORT: BASE_URL.replace(/.*:/, ""),
      SPRING_OUTPUT_ANSI_ENABLED: "NEVER",
    },
    stdio: ["ignore", "pipe", "pipe"],
    shell: true,
  });
  child.stdout.on("data", (d) => process.stdout.write(`   [api] ${d}`));
  child.stderr.on("data", (d) => process.stderr.write(`   [api] ${d}`));
  return child;
}

function pararApi() {
  if (!apiProceso?.pid) return;
  if (process.platform === "win32") {
    spawnSync("taskkill", ["/pid", String(apiProceso.pid), "/T", "/F"], { shell: true });
  }
  apiProceso = null;
  // En Linux/macOS no existe taskkill y matar el wrapper de gradlew NO mata al
  // JVM: sin esto, la siguiente arrancada choca en el puerto ocupado. Liberar
  // el puerto solo se hace aqui si esta API la hemos arrancado nosotros.
  pararApiEnPuerto(new URL(BASE_URL).port || "3000");
}

// ---------------------------------------------------------------- RESET

/**
 * EL PUNTO CLAVE: entre suites, la base de datos tiene que quedar limpia.
 */
async function reiniciarDatos() {
  if (EXTERNO) {
    aviso("modo externo (BASE_URL definido): NO se resetea la BD desde aquí");
    return;
  }
  pararApi();
  pararApiEnPuerto(new URL(BASE_URL).port || "3000");

  const servicios = serviciosComposeEnMarcha();

  if (servicios.includes("tienda-api-rest")) {
    // La API corre dentro de compose con volúmenes persistentes: hay que BORRARLOS
    log("  🧹 docker compose down -v (borra volúmenes: la BD queda limpia)");
    run(`docker compose -f docker-compose.yaml down -v`, { cwd: API_DIR, tolerar: true });
    log("  🐘 levantando solo las bases de datos...");
    run(`docker compose -f docker-compose.yaml up -d ${servicios.filter((s) => s !== "tienda-api-rest").join(" ")}`,
      { cwd: API_DIR, tolerar: true });
    await esperarBases();
    ok("bases de datos sanas y volúmenes limpios");
  } else {
    // API en perfil dev: H2 en memoria + caché simple. Pararla YA es la BD limpia.
    ok("perfil dev (H2 en memoria): parar la API deja la BD de fábrica");
    // Mongo sí es externo (lo usan los pedidos): si no está, lo levantamos
    if (dockerAvailable() && !mongoResponde()) {
      log("  🐘 MongoDB no está: levantando SOLO mongo-db...");
      run(`docker compose -f docker-compose.yaml up -d mongo-db`, { cwd: API_DIR, tolerar: true });
      for (let i = 0; i < 40 && !mongoResponde(); i++) await sleep(1500);
      if (mongoResponde()) ok("MongoDB listo");
      else fallo("MongoDB no ha respondido en 60s");
    } else if (!dockerAvailable()) {
      aviso("sin Docker: los tests de pedidos necesitan MongoDB en el puerto 27017");
    }
  }
}

async function esperarBases() {
  for (let i = 0; i < 60; i++) {
    const res = spawnSync(
      `docker compose -f docker-compose.yaml ps --format "{{.Service}} {{.Health}}"`,
      { cwd: API_DIR, encoding: "utf8", shell: true });
    const lineas = (res.stdout || "").split(/\r?\n/).filter(Boolean);
    const bases = ["postgres-db", "mongo-db", "redis-db"];
    const sanas = bases.filter((b) => lineas.some((l) => l.startsWith(b) && l.includes("healthy")));
    if (sanas.length === bases.length) return;
    await sleep(3000);
  }
}

async function arrancarApiEsperando() {
  log("  🚀 arrancando la API (perfil dev, SSL off)...");
  apiProceso = arrancarApi();
  const arriba = await esperarApi(180000);
  if (!arriba) throw new Error(`La API no ha respondido en ${BASE_URL}`);
  ok(`API arriba en ${BASE_URL}`);
}

// ---------------------------------------------------------------- SUITES

function suiteAutomation() {
  log("\n▶ SUITE 1/3 · automation (Node, 67 peticiones)");
  const res = spawnSync(process.execPath, [path.join(ROOT, "e2e", "automation", "test-runner.mjs")], {
    cwd: ROOT,
    encoding: "utf8",
    shell: false,
    env: { ...process.env, BASE_URL },
  });
  process.stdout.write(res.stdout || "");
  process.stderr.write(res.stderr || "");
  return res.status === 0;
}

function suiteBruno() {
  log("\n▶ SUITE 2/3 · bruno (coleccion e2e/bruno)");
  const coleccion = path.join(ROOT, "e2e", "bruno");
  // Bruno hay que lanzarlo DESDE la raíz de la colección (si no: "You can run
  // only at the root of a collection")
  // -r = recursivo: sin él Bruno solo mira la raíz de la colección (0 peticiones)
  const instalado = disponible("bruno");
  const comando = instalado ? "bruno run . --env local -r" : "npx --yes @usebruno/cli run . --env local -r";
  if (!instalado) aviso("bruno CLI no está instalado: se intenta con npx (@usebruno/cli)");

  const res = spawnSync(comando, {
    cwd: coleccion, encoding: "utf8", shell: true, env: { ...process.env, BASE_URL },
  });
  process.stdout.write(res.stdout || "");
  process.stderr.write(res.stderr || "");

  if (!instalado && (res.status === null || res.status !== 0)) {
    aviso("no se ha podido ejecutar Bruno (¿sin red para bajar el CLI?). Suite SKIP");
    return null; // null = skip
  }
  return res.status === 0;
}

function suiteNewman() {
  log("\n▶ SUITE 3/3 · postman (newman)");
  const dir = path.join(ROOT, "e2e", "postman");
  // Prefiero newman local (rápido); si no, en contenedor (como .NET); si no, npx
  if (disponible("newman")) {
    log("  📮 newman local");
    const res = spawnSync(
      `newman run Tienda-SpringBoot.postman_collection.json -e Tienda-SpringBoot.postman_environment.json --env-var baseUrl=${BASE_URL} --reporters cli,junit,json --reporter-junit-export reports/junit-report.xml --reporter-json-export reports/report.json --delay-request 250`,
      { cwd: dir, encoding: "utf8", shell: true });
    process.stdout.write(res.stdout || "");
    process.stderr.write(res.stderr || "");
    return res.status === 0;
  }
  if (disponible("docker")) {
    log("  🐳 newman en contenedor (postman/newman:alpine)");
    // Dentro de un contenedor "localhost" es el propio contenedor y la suite
    // no llegaria a la API: hay que apuntar al host (el compose resuelve
    // host.docker.internal con extra_hosts, en Windows y en Linux).
    const baseUrlDocker = BASE_URL.replace(
      /^(https?:\/\/)(localhost|127\.0\.0\.1)(:\d+)?/,
      "$1host.docker.internal$3");
    const res = spawnSync(
      `docker compose -f docker-compose.yml run --rm --no-deps newman`,
      { cwd: dir, encoding: "utf8", shell: true, env: { ...process.env, BASE_URL: baseUrlDocker } });
    process.stdout.write(res.stdout || "");
    process.stderr.write(res.stderr || "");
    return res.status === 0;
  }
  aviso("docker no disponible: se intenta con npx newman");
  const res = spawnSync(
    `npx --yes newman run Tienda-SpringBoot.postman_collection.json -e Tienda-SpringBoot.postman_environment.json --env-var baseUrl=${BASE_URL}`,
    { cwd: dir, encoding: "utf8", shell: true });
  process.stdout.write(res.stdout || "");
  process.stderr.write(res.stderr || "");
  return res.status === 0;
}

// ---------------------------------------------------------------- MAIN

async function main() {
  console.log("\n🧪 TiendaDawApi Spring Boot · E2E completo (automation + bruno + newman)");
  console.log(`   baseUrl: ${BASE_URL}   modo: ${EXTERNO ? "externo" : "auto"}\n`);

  const resultados = [];
  const suites = [
    { nombre: "automation", ejecutar: suiteAutomation, necesitaApi: true },
    { nombre: "bruno", ejecutar: suiteBruno, necesitaApi: true },
    { nombre: "postman (newman)", ejecutar: suiteNewman, necesitaApi: true },
  ];

  try {
    for (const [i, suite] of suites.entries()) {
      // ---- RESET ENTRE SUITES ----
      if (i > 0 || !EXTERNO) {
        log(`\n🔁 reset de datos antes de «${suite.nombre}»`);
        await reiniciarDatos();
      }
      if (suite.necesitaApi && !EXTERNO) {
        await arrancarApiEsperando();
      }

      let resultado;
      try {
        resultado = suite.ejecutar();
      } catch (e) {
        fallo(e.message.split("\n")[0]);
        resultado = false;
      }

      if (resultado === null) {
        resultados.push({ suite: suite.nombre, estado: "SKIP" });
      } else if (resultado) {
        resultados.push({ suite: suite.nombre, estado: "OK" });
      } else {
        resultados.push({ suite: suite.nombre, estado: "KO" });
        exitCode = 1;
      }

      if (!EXTERNO) pararApi();
    }
  } catch (e) {
    fallo(e.message);
    exitCode = 1;
  } finally {
    pararApi();
  }

  console.log("\n════════════════════════════════════════");
  for (const r of resultados) {
    const icono = r.estado === "OK" ? "✅" : r.estado === "SKIP" ? "⚠️" : "❌";
    console.log(` ${icono} ${r.suite.padEnd(18)} ${r.estado}`);
  }
  console.log("════════════════════════════════════════");
  process.exit(exitCode);
}

await main();
