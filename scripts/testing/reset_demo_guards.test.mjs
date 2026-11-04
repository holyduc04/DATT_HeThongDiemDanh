import test from 'node:test';
import assert from 'node:assert/strict';
import { resolve } from 'node:path';
import { readFileSync } from 'node:fs';
import { PLAN_FILE, PLAN_SHA, DATASET_SHA, ACTIONS_SHA, TASK, pinnedJson, validatePlan, validateDeleteOrder,
  assertSource, assertIsolated, assertMutationOptions, assertMaintenanceState, assertGate, resetSql } from './reset_demo_guards.mjs';

const plan = pinnedJson(PLAN_FILE, PLAN_SHA);
const dataset = pinnedJson('.local-backups/reset-demo-proposal-20261104.json', DATASET_SHA);
const actions = pinnedJson(resolve(plan.pinnedInputs.actionMap.file), ACTIONS_SHA);
const inventory = JSON.parse(readFileSync('.local-backups/reset-demo-discovery-2026-11-04T064431572Z/schema-inventory.json'));
const source = { ...plan.target, volumes: [plan.target.volume], foreignKeyChecks: 1, tableCount: 79, migrations: 81, failedMigrations: 0 };
const clone = { ...source, serverUuid: 'independent-server-uuid', container: 'reset-demo-isolated', volumes: ['reset-demo-isolated-volume'] };

test('Authority pin và 79/69/10, 13 identities, 12 payroll, 16 role assignments', () => {
  assert.equal(validatePlan(plan, dataset, actions).order.length, 69);
  assert.throws(() => pinnedJson('.local-backups/reset-demo-proposal-20261104.json', '0'.repeat(64)));
});
test('Không bỏ qua CASCADE; thứ tự child-first khớp tất cả FK trừ SET NULL', () => {
  validateDeleteOrder(plan, inventory.foreignKeys);
  const wrong = structuredClone(plan);
  wrong.tables.childFirstDeleteOrder.reverse();
  assert.throws(() => validateDeleteOrder(wrong, inventory.foreignKeys));
});
test('Source cần đúng DB, UUID, container, volume, port, schema/Flyway và FK on', () => {
  assertSource(plan, source);
  assertSource(plan, {...source,migrations:80},80);
  assert.throws(()=>assertSource(plan,{...source,migrations:80},81));
  for (const patch of [{database:'attendance_sys'}, {serverUuid:'other'}, {container:'other'}, {volumes:['other']},
    {foreignKeyChecks:0}, {tableCount:80}, {migrations:79}, {failedMigrations:1}, {publishedPort:'127.0.0.1:3306'}]) {
    assert.throws(() => assertSource(plan, {...source, ...patch}));
  }
});
test('Clone cùng UUID/container/volume nguồn bị từ chối kể cả schema khác', () => {
  assertIsolated(plan, clone);
  for (const patch of [{serverUuid:source.serverUuid}, {container:source.container}, {volumes:['safe',plan.target.volume]}, {database:'candidate'}, {foreignKeyChecks:0}]) {
    assert.throws(() => assertIsolated(plan, {...clone, ...patch}));
  }
});
test('Mutation mặc định đóng; bắt buộc execute+task+SHA+mode', () => {
  const valid = {execute:true, task:TASK, planSha:PLAN_SHA, mode:'rehearsal'};
  assertMutationOptions(valid);
  for (const patch of [{execute:false},{task:'other'},{planSha:'other'},{mode:'other'}]) assert.throws(() => assertMutationOptions({...valid,...patch}));
});
test('Gate stale hoặc chưa có review độc lập không cho chạy', () => {
  const artifacts={toolingSha:'tool',fixtureSha:'fixture'};
  const options={mode:'rehearsal',container:'clone',schemaVersion:81};
  const gate={task:TASK,planSha:PLAN_SHA,...artifacts,toolingReview:'accepted',qaGuardReview:'accepted',mode:'rehearsal',targetContainer:'clone',expectedFlywayVersion:81};
  assertGate(gate,options,artifacts);
  for(const patch of [{toolingSha:'stale'},{fixtureSha:'stale'},{toolingReview:'pending'},{qaGuardReview:'pending'},{targetContainer:source.container},{expectedFlywayVersion:80}]) assert.throws(()=>assertGate({...gate,...patch},options,artifacts));
  assert.throws(()=>assertGate({...gate,mode:'apply'},{...options,mode:'apply'},artifacts));
  assertGate({...gate,mode:'apply'},{...options,mode:'apply',action:'backup'},artifacts);
});
test('Reset DML chỉ DELETE69, FK bật, không DDL/TRUNCATE hay reset AUTO_INCREMENT', () => {
  const text=resetSql(plan).join('\n');
  assert.equal((text.match(/DELETE FROM/g)||[]).length,69);
  assert.ok(text.includes('FOREIGN_KEY_CHECKS = 1'));
  assert.doesNotMatch(text,/TRUNCATE|DROP |ALTER |FOREIGN_KEY_CHECKS\s*=\s*0|AUTO_INCREMENT/);
});
test('Rehearsal không đòi dừng source; apply phải dừng source và cả hai mode đều chặn writer trên đích', () => {
  const sourceServices=['attendance-core-backend','attendance-ngrok'];
  assertMaintenanceState('rehearsal',sourceServices,0,0,'OFF');
  assert.throws(()=>assertMaintenanceState('apply',sourceServices,0,0,'OFF'));
  assertMaintenanceState('apply',[],0,0,'OFF');
  assert.throws(()=>assertMaintenanceState('apply',['attendance-core-backend'],0,0,'OFF'));
  assert.throws(()=>assertMaintenanceState('apply',['attendance-ngrok'],0,0,'OFF'));
  for(const mode of ['apply','rehearsal']) {
    assert.throws(()=>assertMaintenanceState(mode,[],1,0,'OFF'));
    assert.throws(()=>assertMaintenanceState(mode,[],0,1,'OFF'));
    assert.throws(()=>assertMaintenanceState(mode,[],0,0,'ON'));
  }
});
