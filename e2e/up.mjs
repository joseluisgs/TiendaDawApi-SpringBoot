#!/usr/bin/env node
/**
 * Puesta en marcha desde 0 — TiendaDawApi Spring Boot
 *
 * Levanta la infraestructura (contenedores + bases de datos) y la API, y los
 * deja CORRIENDO para que tú ejecutes después la suite E2E que quieras:
 *
 *   node e2e/up.mjs                 # bases + API, todo listo para las suites
 *   node e2e/up.mjs --no-api        # solo los contenedores / bases de datos
 *   node e2e/up.mjs --status        # qué hay levantado ahora mismo
 *   node e2e/up.mjs --down          # para la API, baja todo y BORRA volúmenes (reset)
 *
 * Luego, en otra terminal:
 *   node e2e/automation/test-runner.mjs        # suite Node (67 peticiones)
 *   npx @usebruno/cli run . --env local -r     # suite Bruno (30), desde e2e/bruno
 *   newman run ... / docker compose ...         # suite Postman (29), desde e2e/postman
 *   node e2e/run-all.mjs                       # o las tres seguidas, con reset entre ellas
 *
 * El API corre en perfil `dev` (H2 en memoria + caché simple), con SSL apagado
 * (http://localhost:3000). MongoDB, Redis, PostgreSQL y Cassandra van en
 * contenedores; en dev la aplicación solo necesita de verdad MongoDB (pedidos)
 * y Cassandra (histórico de precios), pero se levantan los cuatro para que
 * `/actuator/health` y las suites sean fieles a producción.
 */

import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "..");                 // TiendaDawApi-SpringBoot
const API_DIR = path.join(ROOT, "tienda-api-spring-boot");
const COMPOSE = "docker-compose.yaml";
const LOG_DIR = path.join(__dirname, "logs");
const API_LOG = path.join(LOG_DIR, "api.log");

const PUERTO = process.env.API_PORT || "3000";
const BASE_URL = process.env.BASE_URL || `http://localhost:${PUERTO}`;
const BASES = ["postgres-db", "mongo-db", "redis-db", "cassandra-db"];

const args = process.argv.slice(2);
const MODO = args.includes("--down") ? "down"
  : args.includes("--status") ? "status"
  : args.includes("--no-api") ? "solo-bases"
  : "todo";

const log = (m) => console.log(m);
const ok = (m) => console.log(`  ✅ ${m}`);
const aviso = (m) => console.log(`  ⚠️ ${m}`);
const fallo = (m) => console.error(`  ❌ ${m}`);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function run(cmd, { cwd = API_DIR, tolerar = false } = {}) {
  const res = spawnSync(cmd, { cwd, encoding: "utf8", shell: true });
  if (res.status !== 0 && !tolerar) {
    throw new Error(`Fallo: ${cmd}\n${((res.stdout || "") + (res.stderr || "")).slice(0, 1200)}`);
  }
  return res;
}

function dockerDisponible() {
  try {
    return spawnSync("docker compose version", { encoding: "utf8", shell: true }).status === 0;
  } catch {
    return false;
  }
}

function composeCorriendo() {
  try {
    const res = spawnSync(`docker compose -f ${COMPOSE} ps --services --status running`,
      { cwd: API_DIR, encoding: "utf8", shell: true });
    return (res.stdout || "").split(/\r?\n/).map((s) => s.trim()).filter(Boolean);
  } catch {
    return [];
  }
}

function estadoBases() {
  try {
    const res = spawnSync(`docker compose -f ${COMPOSE} ps --format "{{.Service}}|{{.Status}}"`,
      { cwd: API_DIR, encoding: "utf8", shell: true });
    return (res.stdout || "").split(/\r?\n/).filter(Boolean).map((l) => {
      const [servicio, estado] = l.split("|");
      return { servicio, estado: estado || "?" };
    });
  } catch {
    return [];
  }
}

async function fetchStatus(url) {
  try {
    const ctrl = new AbortController();
    const t = setTimeout(() => ctrl.abort(), 2500);
    const res = await fetch(url, { signal: ctrl.signal });
    clearTimeout(t);
    return res.status;
  } catch {
    return 0;
  }
}

function apiResponde() {
  return spawnSync(
    process.platform === "win32"
      ? `powershell -NoProfile -Command "(Test-NetConnection -ComputerName localhost -Port ${PUERTO} -InformationLevel Quiet -WarningAction SilentlyContinue)"`
      : `sh -c "nc -z localhost ${PUERTO}"`,
    { encoding: "utf8", shell: true }
  ).stdout.includes("True") || false;
}

function pararApi() {
  try {
    if (process.platform === "win32") {
      spawnSync("powershell", ["-NoProfile", "-Command",
        `Get-NetTCPConnection -LocalPort ${PUERTO} -State Listen -ErrorAction SilentlyContinue | ` +
        `ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }`],
        { encoding: "utf8", shell: false });
    } else {
      spawnSync("sh", ["-c", `lsof -ti:${PUERTO} | xargs -r kill -9`], { encoding: "utf8" });
    }
    return true;
  } catch {
    return false;
  }
}

async function esperarApi(timeoutMs = 180000) {
  // Esperamos el 200 de /actuator/health (no basta con que responda: mientras
  // corren los ApplicationRunner readiness está en OUT_OF_SERVICE y sale 503)
  const inicio = Date.now();
  while (Date.now() - inicio < timeoutMs) {
    if ((await fetchStatus(`${BASE_URL}/actuator/health`)) === 200) return true;
    await sleep(1000);
  }
  return false;
}

// ---------------------------------------------------------------- ACCIONES

async function levantarBases() {
  if (!dockerDisponible()) {
    aviso("Docker no disponible: no se pueden levantar los contenedores");
    aviso("si solo quieres la API en H2, arráncala a mano: cd tienda-api-spring-boot && gradlew bootRun");
    return false;
  }
  const enMarcha = composeCorriendo();
  const faltan = BASES.filter((b) => !enMarcha.includes(b));
  if (faltan.length === 0) {
    ok("las bases de datos ya están levantadas");
    return true;
  }
  log(`🐘 levantando: ${faltan.join(", ")}...`);
  run(`docker compose -f ${COMPOSE} up -d ${faltan.join(" ")}`);

  // Esperamos a que todas estén healthy (Cassandra tarda ~30-60s: es una JVM)
  const limite = Date.now() + 300000;
  while (Date.now() < limite) {
    const estados = estadoBases();
    const nuestras = estados.filter((e) => faltan.includes(e.servicio));
    if (nuestras.length > 0 && nuestras.every((e) => /healthy|Up/.test(e.estado))) {
      ok(`bases sanas: ${nuestras.map((e) => `${e.servicio} (${e.estado})`).join(" · ")}`);
      return true;
    }
    await sleep(4000);
  }
  aviso("alguna base no ha quedado healthy a tiempo; revisa con: docker compose ps");
  return false;
}

function levantarApi() {
  fs.mkdirSync(LOG_DIR, { recursive: true });
  const gradlew = process.platform === "win32" ? "gradlew.bat" : "./gradlew";
  const salida = fs.openSync(API_LOG, "a");
  // Detached: la API tiene que seguir viva cuando este script termine
  const hijo = spawn(`${gradlew} bootRun --console=plain`, {
    cwd: API_DIR,
    env: {
      ...process.env,
      PERFIL: "dev",
      SSL_ENABLED: "false",
      API_PORT: PUERTO,
      SPRING_OUTPUT_ANSI_ENABLED: "NEVER",
    },
    stdio: ["ignore", salida, salida],
    detached: true,
    // En Windows sin esto el proceso abre una consola NUEVA en el escritorio
    windowsHide: true,
    shell: true,
  });
  hijo.unref();
  fs.closeSync(salida);
  return hijo;
}

function estado() {
  log("\n📊 Estado del entorno");
  if (dockerDisponible()) {
    const bases = estadoBases();
    if (bases.length === 0) {
      log("   contenedores: ninguno levantado");
    } else {
      for (const b of bases) log(`   🐘 ${b.servicio.padEnd(14)} ${b.estado}`);
    }
  } else {
    log("   Docker: no disponible");
  }
  const puerto = apiResponde();
  log(`   🚀 API ${BASE_URL}: ${puerto ? "escuchando" : "parada"}`);
}

async function main() {
  console.log("\n🌱 TiendaDawApi Spring Boot · puesta en marcha");

  if (MODO === "status") {
    estado();
    return;
  }

  if (MODO === "down") {
    log("\n🛑 Parando la API...");
    if (pararApi()) ok("API parada"); else aviso("no había API escuchando");
    if (dockerDisponible()) {
      log("🛑 docker compose down -v (borra volúmenes: las bases quedan de fábrica)...");
      run(`docker compose -f ${COMPOSE} down -v`, { tolerar: true });
      ok("contenedores parados y volúmenes borrados");
    }
    console.log("\nListo. Para volver a empezar: node e2e/up.mjs\n");
    return;
  }

  await levantarBases();

  if (MODO === "solo-bases") {
    estado();
    console.log(`
Ahora levanta tú la API y ejecuta la suite que quieras:
  cd tienda-api-spring-boot && .\\gradlew.bat bootRun
  (en otra terminal) node e2e/automation/test-runner.mjs
`);
    return;
  }

  if (apiResponde()) {
    ok(`la API ya escucha en ${BASE_URL}: no se arranca otra`);
  } else {
    log("🚀 arrancando la API (perfil dev, SSL off)...");
    levantarApi();
    const arriba = await esperarApi(180000);
    if (!arriba) {
      fallo(`la API no ha llegado a /actuator/health=200 en 180s (log: ${API_LOG})`);
      process.exit(1);
    }
    ok(`API lista en ${BASE_URL} (log: ${API_LOG})`);
  }

  estado();
  console.log(`
──────────────────────────────────────────────────────
 Entorno listo. Ejecuta la suite que quieras:

   # 1) automation (Node, 67 peticiones)
   node e2e/automation/test-runner.mjs

   # 2) bruno (30 peticiones) — desde su carpeta
   cd e2e/bruno && npx @usebruno/cli run . --env local -r

   # 3) postman/newman (29 peticiones) — desde su carpeta
   cd e2e/postman && newman run Tienda-SpringBoot.postman_collection.json \\
     -e Tienda-SpringBoot.postman_environment.json

   # ...o las tres seguidas con reset de BD entre ellas
   node e2e/run-all.mjs

 Para resetear TODO (API + contenedores + volúmenes):
   node e2e/up.mjs --down
──────────────────────────────────────────────────────
`);
}

await main();
