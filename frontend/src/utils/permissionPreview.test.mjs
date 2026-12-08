import test from 'node:test';
import assert from 'node:assert/strict';
import { buildPermissionPreview } from './permissionPreview.js';

test('tài khoản mới chỉ xem trước quyền nền theo vai trò nhân viên và domain', () => {
  const hr = buildPermissionPreview('ROLE_STAFF', 'HR');
  assert.ok(hr.domain.includes('user:onboard'));
  assert.ok(hr.domain.includes('contract:salary_propose'));
  assert.ok(!hr.domain.includes('payroll:hr_confirm'));
  assert.ok(!Object.hasOwn(hr, 'management'));
  assert.ok(!JSON.stringify(hr).includes('report:executive'));

  const payroll = buildPermissionPreview('ROLE_STAFF', 'PAYROLL');
  assert.ok(payroll.domain.includes('payroll:calculate'));
  assert.ok(payroll.domain.includes('disbursement:create'));
  assert.ok(!payroll.domain.includes('payroll:verify'));
  assert.ok(!payroll.domain.includes('payroll:approve'));
  assert.ok(!payroll.domain.includes('payroll:reconcile_paid'));

  const business = buildPermissionPreview('ROLE_STAFF', 'BUSINESS');
  assert.deepEqual(business.domain, []);

  const employeeHr = buildPermissionPreview('ROLE_EMPLOYEE', 'HR');
  assert.deepEqual(employeeHr, hr);
});
