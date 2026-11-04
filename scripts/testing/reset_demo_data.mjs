#!/usr/bin/env node
/** Công cụ bảo trì opt-in. Không gọi từ startup/CI; không in dữ liệu SQL hoặc credential. */
import { closeSync, mkdirSync, openSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { resolve, relative, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';
import { PLAN_FILE, PLAN_SHA, DATASET_SHA, ACTIONS_SHA, TASK, sha256, requireThat, pinnedJson,
  validatePlan, validateDeleteOrder, assertSource, assertIsolated, assertMutationOptions, assertMaintenanceState, assertGate } from './reset_demo_guards.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..');
const privateRoot = resolve(root, '.local-backups');
const fixtureFile = resolve(root, 'scripts/testing/fixtures/demo-reset-20261104.json');
const harnessFile = resolve(root, 'core-backend/src/test/java/com/attendance/testing/DemoDataResetHarnessTest.java');
const optionNames = new Set(['action', 'mode', 'container', 'volume', 'plan-sha', 'task', 'gate', 'backup', 'backup-sha', 'output', 'execute', 'schema-version']);
function parseArgs(args) {
  const options = { action: 'plan', mode: 'rehearsal', execute: false };
  for (let i = 0; i < args.length; i++) {
    const key = args[i].replace(/^--/, '');
    requireThat(args[i].startsWith('--') && optionNames.has(key), 'Tham số không được hỗ trợ');
    if (key === 'execute') options.execute = true;
    else { requireThat(i + 1 < args.length && !args[i + 1].startsWith('--'), `Thiếu giá trị ${key}`); options[key] = args[++i]; }
  }
  requireThat(['plan', 'inspect', 'backup', 'restore-isolated', 'migrate-schema', 'migration-noop', 'reset-seed', 'verify', 'workflow'].includes(options.action), 'Sai action');
  options.planSha = options['plan-sha'];
  options.schemaVersion = Number(options['schema-version'] ?? 81);
  requireThat([80, 81].includes(options.schemaVersion), 'Schema version chỉ 80 hoặc 81');
  if (['reset-seed','verify','workflow','migration-noop'].includes(options.action)) requireThat(options.schemaVersion === 81, 'Reset/seed/workflow cần V81');
  return options;
}
function privatePath(path) {
  const absolute = resolve(root, path ?? '');
  const rel = relative(privateRoot, absolute);
  requireThat(rel && !rel.startsWith('..') && !resolve(absolute).endsWith('.env'), 'Artifact phải nằm trong .local-backups');
  return absolute;
}
function docker(args, input, outputFd) {
  const result = spawnSync('docker', args, { input, encoding: outputFd == null ? 'utf8' : undefined,
    stdio: outputFd == null ? ['pipe', 'pipe', 'pipe'] : ['pipe', outputFd, 'pipe'], maxBuffer: 32 * 1024 * 1024 });
  // Raw stderr có thể chứa dữ liệu/SQL; không đưa ra terminal hoặc exception.
  requireThat(!result.error && result.status === 0, `Docker operation thất bại (exit ${result.status ?? 'unavailable'}); giữ maintenance`);
  return result.stdout;
}
const mysqlScript = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql --user=root --batch --raw --skip-column-names --default-character-set=utf8mb4';
function sql(container, text) { return docker(['exec', '-i', container, 'sh', '-c', mysqlScript], text); }
function identity(plan, container) {
  requireThat(/^[a-zA-Z0-9][a-zA-Z0-9_.-]+$/.test(container ?? ''), 'Thiếu tên container hợp lệ');
  const inspect = JSON.parse(docker(['inspect', container]))[0];
  requireThat(inspect.State.Running === true, 'MySQL container chưa chạy');
  const row = sql(container, `SELECT @@server_uuid, @@version, @@foreign_key_checks,
    (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='attendance_current' AND table_type='BASE TABLE');`).trim().split('\t');
  const historyExists = sql(container, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='attendance_current' AND table_name='flyway_schema_history';").trim() === '1';
  const hist = historyExists ? sql(container, 'SELECT SUM(success=1), SUM(success=0) FROM attendance_current.flyway_schema_history;').trim().split('\t') : ['0', '0'];
  const ports = inspect.NetworkSettings.Ports['3306/tcp'] ?? [];
  const published = ports.map((p) => `${p.HostIp === '0.0.0.0' ? '127.0.0.1' : p.HostIp}:${p.HostPort}`);
  return { database: plan.target.database, container: inspect.Name.replace(/^\//, ''), serverUuid: row[0], mysql: row[1],
    foreignKeyChecks: Number(row[2]), tableCount: Number(row[3]), migrations: Number(hist[0]), failedMigrations: Number(hist[1]),
    volumes: inspect.Mounts.map((m) => m.Name ?? m.Source), publishedPort: published.find((p) => p === plan.target.publishedPort) ?? published[0] };
}
function assertMaintenance(container, mode) {
  const names = docker(['ps', '--format', '{{.Names}}']).trim().split(/\r?\n/);
  const active = sql(container, `SELECT COUNT(*) FROM information_schema.processlist
    WHERE ID<>CONNECTION_ID() AND USER NOT IN ('event_scheduler','system user');`).trim();
  assertMaintenanceState(mode, names, Number(active), Number(sql(container, 'SELECT COUNT(*) FROM information_schema.innodb_trx;').trim()),
    sql(container, 'SELECT @@event_scheduler;').trim());
}
function toolingDigest() {
  const paths = [fileURLToPath(import.meta.url), resolve(root, 'scripts/testing/reset_demo_guards.mjs'), harnessFile,
    resolve(root, 'core-backend/src/main/resources/db/migration/V81__add_payroll_hr_confirmed_state.sql')];
  return sha256(paths.map((p) => sha256(readFileSync(p))).join('\n'));
}
function main() {
  const options = parseArgs(process.argv.slice(2));
  const plan = pinnedJson(resolve(root, PLAN_FILE), PLAN_SHA);
  requireThat(sha256(readFileSync(resolve(root, plan.compatibility.file))) === plan.compatibility.sha256, 'Migration V81 hash drift');
  const dataset = pinnedJson(resolve(privateRoot, 'reset-demo-proposal-20261104.json'), DATASET_SHA);
  const actions = pinnedJson(resolve(root, plan.pinnedInputs.actionMap.file), ACTIONS_SHA);
  const classification = validatePlan(plan, dataset, actions);
  const inventory = JSON.parse(readFileSync(resolve(dirname(resolve(root, plan.pinnedInputs.actionMap.file)), 'schema-inventory.json')));
  validateDeleteOrder(plan, inventory.foreignKeys);
  const fixture = JSON.parse(readFileSync(fixtureFile));
  for (const k of ['branches','departments','jobTitles','accounts','financialFixtureConfig','shifts','pendingNovemberFixtures']) {
    requireThat(JSON.stringify(fixture[k]) === JSON.stringify(dataset[k]), `Fixture lệch proposal: ${k}`);
  }
  requireThat(JSON.stringify(fixture.deleteOrder) === JSON.stringify(classification.order), 'Fixture lệch delete order');
  requireThat(JSON.stringify(fixture.preserveTables) === JSON.stringify(plan.tables.preserve), 'Fixture lệch catalogs');
  requireThat(JSON.stringify(fixture.marker) === JSON.stringify(plan.datasetInvariant.syntheticMarker), 'Fixture lệch synthetic marker');
  requireThat(JSON.stringify(fixture.periods) === JSON.stringify(dataset.periodsAndMarkers), 'Fixture lệch kỳ/dates');
  const artifacts = { fixtureSha: sha256(readFileSync(fixtureFile)), toolingSha: toolingDigest() };
  const summary = { task: TASK, action: options.action, mode: options.mode, dryRun: !options.execute, planSha: PLAN_SHA,
    ...artifacts, tables: 79, reset: 69, preserve: 10, accounts: 13, payrollSubjects: 12 };
  if (options.action === 'plan' || (!options.execute && options.action !== 'inspect')) { console.log(JSON.stringify(summary, null, 2)); return; }
  const actual = identity(plan, options.container);
  options.mode === 'apply' ? assertSource(plan, actual, options.schemaVersion) : assertIsolated(plan, actual);
  if (options.action === 'inspect') { console.log(JSON.stringify({ ...summary, actual }, null, 2)); return; }
  assertMutationOptions(options);
  requireThat(options.action !== 'workflow' || options.mode === 'rehearsal', 'Workflow chỉ chạy trên clone rehearsal');
  requireThat(options.action !== 'migration-noop' || options.mode === 'rehearsal', 'No-op migration probe chỉ chạy trên clone');
  requireThat(options.volume && actual.volumes.includes(options.volume), 'Thiếu volume target explicit');
  const gatePath = privatePath(options.gate);
  const gateBytes = readFileSync(gatePath);
  const gate = JSON.parse(gateBytes);
  assertGate(gate, options, artifacts);
  assertMaintenance(options.container, options.mode);
  const output = privatePath(options.output);
  mkdirSync(dirname(output), { recursive: true });
  const env = { ...process.env, RESET_DEMO_ENABLED: 'true', RESET_DEMO_TASK: TASK, RESET_DEMO_PLAN_SHA: PLAN_SHA,
    RESET_DEMO_MODE: options.mode, RESET_DEMO_ACTION: options.action, RESET_DEMO_FIXTURE: fixtureFile,
    RESET_DEMO_FIXTURE_SHA: artifacts.fixtureSha, RESET_DEMO_SERVER_UUID: actual.serverUuid,
    RESET_DEMO_CONTAINER: actual.container, RESET_DEMO_VOLUME: options.volume, RESET_DEMO_EVIDENCE: output,
    RESET_DEMO_GATE: gatePath, RESET_DEMO_GATE_SHA: sha256(gateBytes), RESET_DEMO_TOOLING_SHA: artifacts.toolingSha,
    RESET_DEMO_EXPECTED_FLYWAY: String(options.schemaVersion), RESET_DEMO_MIGRATION_SHA: plan.compatibility.sha256 };
  if (options.action === 'backup') {
    requireThat(options.mode === 'apply', 'Fresh backup chỉ từ nguồn đã quiescent');
    const backup = privatePath(options.backup);
    const fd = openSync(backup, 'wx', 0o600);
    try {
      docker(['exec', options.container, 'sh', '-c', 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump --user=root --single-transaction --routines --triggers --events --hex-blob --no-tablespaces --set-gtid-purged=OFF --databases attendance_current'], undefined, fd);
    } finally { closeSync(fd); }
    const bytes = readFileSync(backup);
    requireThat(bytes.subarray(-1024).toString('utf8').includes('Dump completed'), 'Dump thiếu footer');
    writeFileSync(output, JSON.stringify({ ...summary, actual, backupSha: sha256(bytes), backupBytes: statSync(backup).size }, null, 2), { mode: 0o600, flag: 'wx' });
  } else if (options.action === 'restore-isolated') {
    requireThat(options.mode === 'rehearsal', 'Dump CREATE DATABASE/USE chỉ được restore trên server cô lập');
    const bytes = readFileSync(privatePath(options.backup));
    requireThat(/^[a-f0-9]{64}$/.test(options['backup-sha'] ?? '') && sha256(bytes) === options['backup-sha'], 'Sai backup SHA');
    requireThat(gate.backupSha === options['backup-sha'], 'Backup chưa được pin vào gate restore');
    requireThat(bytes.subarray(-1024).toString('utf8').includes('Dump completed'), 'Dump thiếu footer');
    // Không chọn -D candidate: full dump có CREATE DATABASE/USE attendance_current.
    sql(options.container, bytes);
    writeFileSync(output, JSON.stringify({ ...summary, actual: identity(plan, options.container), restoredBackupSha: options['backup-sha'] }, null, 2), { mode: 0o600, flag: 'wx' });
  } else {
    requireThat(['migrate-schema', 'migration-noop', 'reset-seed', 'verify', 'workflow'].includes(options.action), 'Action chưa hỗ trợ');
    requireThat(env.RESET_DEMO_JDBC_URL && env.RESET_DEMO_DB_PASSWORD, 'Thiếu JDBC URL/password qua env riêng');
    requireThat(!readFileSync(harnessFile, 'utf8').includes('IMPLEMENTATION_PENDING'), 'Harness chưa sẵn sàng');
    const logFile = `${output}.private.log`;
    const logFd = openSync(logFile, 'wx', 0o600);
    try {
      const command = process.platform === 'win32' ? 'cmd.exe' : 'mvn';
      const args = process.platform === 'win32' ? ['/d', '/s', '/c', 'mvn.cmd -q -Dtest=DemoDataResetHarnessTest test'] : ['-q','-Dtest=DemoDataResetHarnessTest','test'];
      const result = spawnSync(command, args, { cwd: resolve(root, 'core-backend'), env, stdio: ['ignore', logFd, logFd] });
      requireThat(!result.error && result.status === 0, 'Harness thất bại; giữ maintenance và thực hiện recovery đã kiểm chứng');
    } finally { closeSync(logFd); }
  }
  console.log(JSON.stringify({ ...summary, completed: true, evidence: relative(root, output) }, null, 2));
}
try { main(); } catch (error) { console.error(`DỪNG: ${error.message}`); process.exitCode = 1; }
