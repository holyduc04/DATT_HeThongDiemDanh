import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';

export const PLAN_FILE = '.local-backups/reset-demo-v81-extension-plan-20261104.json';
export const PLAN_SHA = '8131b36956a49169b9557b078d442dbdabd30b6282afa859946b4c6cb0195c61';
export const DATASET_SHA = 'c011e7701066bffa8d1e633fee8321d2d1223fa0a0fec4896dca7ae9c9b83a6b';
export const ACTIONS_SHA = '4d8e6f3aed69cf1e75c0d44ce9aa6cf966c9a7f24cda0919c6e9af25a31f8605';
export const TASK = 'RESET-DEMO-DATA-20261104';
export const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex');
export function requireThat(condition, message) {
  if (!condition) throw new Error(message);
}
export function pinnedJson(file, expected) {
  const bytes = readFileSync(file);
  requireThat(sha256(bytes) === expected, `Hash không khớp: ${file}`);
  return JSON.parse(bytes);
}
export function validatePlan(plan, dataset, actions) {
  requireThat(plan.task === TASK && dataset.task === TASK && actions.task === TASK, 'Sai task');
  requireThat(plan.target.database === 'attendance_current', 'Sai database được duyệt');
  const names = actions.actionMap.map((row) => row.table);
  requireThat(names.length === 79 && new Set(names).size === 79, 'Inventory phải có đúng 79 bảng');
  const preserved = actions.actionMap.filter((r) => r.action === 'PRESERVE_CATALOG_DATA').map((r) => r.table).sort();
  requireThat(preserved.length === 10 && JSON.stringify(preserved) === JSON.stringify([...plan.tables.preserve].sort()), 'Sai 10 catalog');
  const order = plan.tables.childFirstDeleteOrder;
  requireThat(order.length === 69 && new Set(order).size === 69, 'Sai 69 bảng reset');
  requireThat(order.every((t) => /^[a-z_]+$/.test(t) && names.includes(t) && !preserved.includes(t)), 'Bảng reset ngoài allowlist');
  requireThat(dataset.accounts.length === 13 && dataset.accounts.filter((a) => a.payrollSubject).length === 12, 'Sai số tài khoản/đối tượng lương');
  requireThat(dataset.accounts.reduce((n, a) => n + 1 + a.additionalRoles.length, 0) === 16, 'Sai số role assignments');
  for (const [key, count] of Object.entries({ branches: 2, departments: 7, jobTitles: 7, shifts: 2 })) {
    requireThat(dataset[key].length === count, `Sai số ${key}`);
  }
  return { preserved, order };
}
export function validateDeleteOrder(plan, foreignKeys) {
  const order = plan.tables.childFirstDeleteOrder;
  const mutable = new Set(order);
  for (const fk of foreignKeys) {
    requireThat(mutable.has(fk.child_table) || !mutable.has(fk.parent_table), 'Catalog tham chiếu dữ liệu mutable');
    if (fk.delete_rule === 'SET NULL' || !mutable.has(fk.child_table) || !mutable.has(fk.parent_table)) continue;
    requireThat(order.indexOf(fk.child_table) < order.indexOf(fk.parent_table), `Thứ tự FK không hợp lệ: ${fk.constraint_name}`);
  }
}
export function assertSource(plan, actual, expectedVersion = 81) {
  const target = plan.target;
  requireThat(actual.database === target.database && actual.serverUuid === target.serverUuid, 'Sai database/server UUID nguồn');
  requireThat(actual.container === target.container && actual.volumes.includes(target.volume), 'Sai container/volume nguồn');
  requireThat(actual.mysql === target.mysql && actual.foreignKeyChecks === 1, 'Sai MySQL hoặc FK checks tắt');
  requireThat([80, 81].includes(expectedVersion) && actual.tableCount === 79 && actual.migrations === expectedVersion && actual.failedMigrations === 0, 'Schema/Flyway drift');
  requireThat(actual.publishedPort === target.publishedPort, 'Sai published port nguồn');
}
export function assertIsolated(plan, actual) {
  requireThat(actual.database === plan.target.database, 'Isolated restore vẫn phải giữ tên database trong dump');
  requireThat(actual.serverUuid && actual.serverUuid !== plan.target.serverUuid, 'Rehearsal không được dùng server nguồn');
  requireThat(actual.container && actual.container !== plan.target.container, 'Rehearsal không được dùng container nguồn');
  requireThat(actual.volumes.length > 0 && !actual.volumes.includes(plan.target.volume), 'Rehearsal không được mount volume nguồn');
  requireThat(actual.mysql === plan.target.mysql && actual.foreignKeyChecks === 1, 'Sai MySQL hoặc FK checks tắt');
}
export function assertMutationOptions(options) {
  requireThat(options.execute === true, 'Mặc định chỉ dry-run');
  requireThat(options.planSha === PLAN_SHA && options.task === TASK, 'Thiếu opt-in task/plan SHA chính xác');
  requireThat(['rehearsal', 'apply'].includes(options.mode), 'Sai mode');
}
export function assertMaintenanceState(mode, names, activeConnections, activeTransactions, eventScheduler) {
  if (mode === 'apply') requireThat(!names.some((name) => ['attendance-core-backend','attendance-backend','attendance-ngrok'].includes(name.toLowerCase())), 'Backend/ngrok nguồn phải dừng trước backup/reset');
  requireThat(activeConnections === 0, 'Còn kết nối DB khác; chưa quiescent');
  requireThat(activeTransactions === 0, 'Còn transaction hoạt động');
  requireThat(eventScheduler === 'OFF', 'Event scheduler phải tắt từ cấu hình bảo trì');
}
export function assertGate(gate, options, artifacts) {
  requireThat(gate.task === TASK && gate.planSha === PLAN_SHA, 'Sai gate authority');
  requireThat(gate.toolingSha === artifacts.toolingSha && gate.fixtureSha === artifacts.fixtureSha, 'Gate stale so với tooling/fixture');
  requireThat(gate.toolingReview === 'accepted' && gate.qaGuardReview === 'accepted', 'Chưa có review guard độc lập');
  requireThat(gate.mode === options.mode && gate.targetContainer === options.container, 'Gate sai mode/target');
  requireThat(gate.expectedFlywayVersion === options.schemaVersion, 'Gate sai schema version của action');
  if (options.mode === 'apply' && options.action !== 'backup') {
    for (const key of ['writersStopped', 'freshBackupRestored', 'resetSeedRehearsed', 'workflowVerified', 'recoveryVerified']) {
      requireThat(gate[key] === true, `Chưa đạt gate: ${key}`);
    }
    requireThat(typeof gate.backupSha === 'string' && /^[0-9a-f]{64}$/.test(gate.backupSha), 'Thiếu fresh backup hash');
    requireThat(typeof gate.rehearsalEvidenceSha === 'string' && /^[0-9a-f]{64}$/.test(gate.rehearsalEvidenceSha), 'Thiếu rehearsal evidence hash');
  }
}
export function resetSql(plan) {
  return ['SET SESSION FOREIGN_KEY_CHECKS = 1;', 'START TRANSACTION;', ...plan.tables.childFirstDeleteOrder.map((t) => `DELETE FROM \`${t}\`;`)];
}
