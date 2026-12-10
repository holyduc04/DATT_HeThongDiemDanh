import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { App as AntdApp, Button, Checkbox, Drawer, Form, Input, Popconfirm, Select, Switch, Table, Tag } from 'antd';
import { Edit2, Plus, RefreshCw, Search, Shield, Trash2 } from 'lucide-react';
import rbacApi from '../../api/rbacApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import { AUTHORIZATION_SCOPE_OPTIONS, getPermissionLabel } from '../../utils/displayLabels';

const MODULE_LABELS = {
  ATTENDANCE: 'Chấm công',
  AUDIT: 'Kiểm toán & Nhật ký',
  COMPENSATION: 'Lương & Chế độ',
  CORRECTION: 'Giải trình công',
  DISBURSEMENT: 'Lệnh chi lương',
  FACE: 'Nhận diện khuôn mặt',
  HOLIDAY: 'Ngày lễ & Lịch nghỉ',
  INSURANCE: 'Bảo hiểm',
  LEAVE: 'Nghỉ phép & Tăng ca',
  ORG: 'Cơ cấu tổ chức',
  ORGANIZATION: 'Cơ cấu tổ chức',
  PAYROLL: 'Bảng lương',
  POLICY: 'Chính sách & Quy chế',
  RBAC: 'Vai trò & Phân quyền',
  REPORT: 'Báo cáo & Tổng quan',
  ROLE: 'Vai trò & Phân quyền',
  SALARY: 'Lương & Hợp đồng',
  SALARY_ADVANCE: 'Tạm ứng lương',
  SCHEDULE: 'Phân ca & Lịch làm việc',
  SHIFT: 'Ca làm việc',
  SYSTEM: 'Cấu hình hệ thống',
  TIMESHEET: 'Bảng công kỳ',
  USER: 'Hồ sơ nhân sự',
};

const getModuleLabel = (moduleKey) => {
  if (!moduleKey) return 'Khác';
  const normalized = String(moduleKey).trim().toUpperCase().replace(/[\s-]+/g, '_');
  return MODULE_LABELS[normalized] || 'Nghiệp vụ khác';
};

const inferDefaultScope = (permissionCode) => {
  const code = String(permissionCode || '').toLowerCase();
  if (code.includes('_own') || code.endsWith(':checkin') || code.includes('swap_propose') || code.includes('swap_accept')) {
    return 'SCOPE_SELF';
  }
  return 'SCOPE_TENANT';
};

export const ManageRoles = () => {
  const { message } = AntdApp.useApp();
  const { hasPermission } = useAuth();
  const canManageRoles = hasPermission('role:manage');
  const [form] = Form.useForm();
  const [roles, setRoles] = useState([]);
  const [permissions, setPermissions] = useState([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState(null);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [error, setError] = useState('');
  const [permSearch, setPermSearch] = useState('');
  const [onlySelected, setOnlySelected] = useState(false);

  // State ma trận quyền độc lập để thao tác mượt mà cho 40+ quyền
  const [selectedSet, setSelectedSet] = useState(() => new Set());
  const [scopeMap, setScopeMap] = useState({});

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [roleData, permissionData] = await Promise.all([rbacApi.getRoles(), rbacApi.getAllPermissions()]);
      const activeRoleCodes = new Set(['ROLE_INTERN', 'ROLE_EMPLOYEE', 'ROLE_STAFF', 'ROLE_MANAGER', 'ROLE_DIRECTOR', 'ROLE_ADMIN']);
      setRoles(Array.isArray(roleData) ? roleData.filter((role) => activeRoleCodes.has(role.roleCode)) : []);
      setPermissions(Array.isArray(permissionData) ? permissionData : []);
    } catch (err) {
      setError(getErrorMessage(err, UI_MESSAGES.system.loadRolesFailed));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const permissionGroups = useMemo(() => {
    const query = permSearch.trim().toLowerCase();
    const groups = new Map();
    for (const perm of permissions) {
      const displayName = perm.name || getPermissionLabel(perm.code);
      const isSelected = selectedSet.has(perm.code);
      if (onlySelected && !isSelected) continue;
      if (query && !displayName.toLowerCase().includes(query) && !String(perm.code || '').toLowerCase().includes(query)) {
        continue;
      }
      const modKey = perm.module || (String(perm.code || '').split(':')[0] || 'OTHER').toUpperCase();
      const modLabel = getModuleLabel(modKey);
      if (!groups.has(modLabel)) groups.set(modLabel, []);
      groups.get(modLabel).push({ ...perm, displayName });
    }
    return Array.from(groups.entries()).map(([label, items]) => ({ label, items }));
  }, [permissions, permSearch, onlySelected, selectedSet]);

  const openCreate = () => {
    setEditing(null);
    setPermSearch('');
    setOnlySelected(false);
    setSelectedSet(new Set());
    setScopeMap({});
    form.resetFields();
    setDrawerOpen(true);
  };

  const openEdit = (role) => {
    setEditing(role);
    setPermSearch('');
    setOnlySelected(false);
    const codes = Array.isArray(role.permissionCodes) ? role.permissionCodes : [];
    const existingScopes = role.permissionScopeTypes || {};
    const nextScopes = {};
    for (const code of codes) {
      nextScopes[code] = existingScopes[code] || inferDefaultScope(code);
    }
    setSelectedSet(new Set(codes));
    setScopeMap(nextScopes);
    form.setFieldsValue({
      roleCode: role.roleCode,
      roleName: role.roleName,
      description: role.description || '',
    });
    setDrawerOpen(true);
  };

  const togglePermission = (code, checked) => {
    setSelectedSet((prev) => {
      const next = new Set(prev);
      if (checked) next.add(code);
      else next.delete(code);
      return next;
    });
    if (checked) {
      setScopeMap((prev) => ({ ...prev, [code]: prev[code] || inferDefaultScope(code) }));
    }
  };

  const toggleGroup = (items, selectAll) => {
    setSelectedSet((prev) => {
      const next = new Set(prev);
      for (const item of items) {
        if (selectAll) next.add(item.code);
        else next.delete(item.code);
      }
      return next;
    });
    if (selectAll) {
      setScopeMap((prev) => {
        const next = { ...prev };
        for (const item of items) {
          if (!next[item.code]) next[item.code] = inferDefaultScope(item.code);
        }
        return next;
      });
    }
  };

  const changeScope = (code, value) => {
    setScopeMap((prev) => ({ ...prev, [code]: value }));
  };

  const save = async (values) => {
    const permissionCodes = Array.from(selectedSet);
    const permissionScopeTypes = {};
    for (const code of permissionCodes) {
      const scope = scopeMap[code];
      if (!scope) {
        message.error('Vui lòng chọn phạm vi dữ liệu cho tất cả các quyền đã chọn.');
        return;
      }
      permissionScopeTypes[code] = scope;
    }

    setSaving(true);
    try {
      const request = {
        roleCode: values.roleCode,
        roleName: values.roleName,
        description: values.description,
        permissionCodes,
        permissionScopeTypes,
      };
      if (editing) await rbacApi.updateRole(editing.id, request);
      else await rbacApi.createRole(request);
      message.success(editing ? 'Đã cập nhật vai trò và đồng bộ quyền hiệu lực.' : 'Đã tạo vai trò mới.');
      setDrawerOpen(false);
      await load();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.system.saveRoleFailed));
    } finally {
      setSaving(false);
    }
  };

  const remove = async (role) => {
    try {
      await rbacApi.deleteRole(role.id);
      message.success('Đã xóa vai trò.');
      await load();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.system.deleteRoleFailed));
    }
  };

  return (
    <div className="space-y-4 pb-8">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white px-5 py-4">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-50 text-indigo-600">
            <Shield size={20} />
          </div>
          <div>
            <div className="text-sm font-semibold text-slate-800">Danh mục vai trò & ma trận quyền</div>
            <p className="text-xs text-slate-500">Xem và cấu hình quyền kèm phạm vi dữ liệu cho vai trò mặc định hoặc tùy chỉnh.</p>
          </div>
        </div>
        <div className="flex gap-2">
          <Button icon={<RefreshCw size={15} />} onClick={load} loading={loading}>Làm mới</Button>
          {canManageRoles && <Button type="primary" icon={<Plus size={15} />} onClick={openCreate}>Thêm vai trò</Button>}
        </div>
      </div>

      {error && <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">{error}</p>}

      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
        <Table
          rowKey="id"
          loading={loading}
          dataSource={roles}
          pagination={{ pageSize: 10, hideOnSinglePage: true }}
          scroll={{ x: 650 }}
          columns={[
            {
              title: 'Vai trò',
              dataIndex: 'roleName',
              render: (name, role) => (
                <div>
                  <div className="font-semibold text-slate-800">{name || 'Chưa xác định'}</div>
                  {role.description && <div className="mt-0.5 text-xs text-slate-500">{role.description}</div>}
                </div>
              ),
            },
            {
              title: 'Loại',
              dataIndex: 'isSystemDefault',
              width: 130,
              render: (value) => <Tag color={value ? 'blue' : 'green'}>{value ? 'Mặc định' : 'Tùy chỉnh'}</Tag>,
            },
            {
              title: 'Số quyền',
              dataIndex: 'permissionCodes',
              width: 150,
              render: (codes, role) => (
                <button
                  type="button"
                  onClick={() => openEdit(role)}
                  className="inline-flex items-center gap-1 rounded-full bg-indigo-50 px-2.5 py-1 text-xs font-semibold text-indigo-700 transition hover:bg-indigo-100"
                >
                  {(codes || []).length} quyền
                </button>
              ),
            },
            ...(canManageRoles ? [{
              title: 'Thao tác',
              width: 180,
              render: (_, role) => (
                <div className="flex items-center gap-3">
                  <button
                    type="button"
                    onClick={() => openEdit(role)}
                    className="inline-flex items-center gap-1.5 text-sm font-medium text-indigo-700 hover:underline"
                  >
                    <Edit2 size={14} />
                    <span>Xem & Sửa</span>
                  </button>
                  {!role.isSystemDefault && (
                    <Popconfirm title="Xóa vai trò tùy chỉnh này?" okText="Xóa" cancelText="Hủy" onConfirm={() => remove(role)}>
                      <button type="button" className="inline-flex items-center gap-1 text-sm font-medium text-rose-600 hover:underline">
                        <Trash2 size={14} />
                        <span>Xóa</span>
                      </button>
                    </Popconfirm>
                  )}
                </div>
              ),
            }] : []),
          ]}
        />
      </div>

      <Drawer
        title={
          <div className="flex items-center gap-2">
            <span>{editing ? `Cấu hình vai trò: ${editing.roleName}` : 'Tạo vai trò mới'}</span>
            {editing?.isSystemDefault && <Tag color="blue">Mặc định</Tag>}
          </div>
        }
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        width={820}
        destroyOnClose
        extra={
          <div className="flex gap-2">
            <Button onClick={() => setDrawerOpen(false)}>{canManageRoles ? 'Hủy' : 'Đóng'}</Button>
            {canManageRoles && <Button type="primary" loading={saving} onClick={() => form.submit()}>Lưu thay đổi</Button>}
          </div>
        }
      >
        <Form form={form} layout="vertical" onFinish={save} className="space-y-4">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <Form.Item
              name="roleCode"
              label="Mã vai trò"
              rules={[{ required: true, message: 'Nhập mã vai trò.' }]}
            >
              <Input disabled={Boolean(editing)} placeholder="Ví dụ: ROLE_HR_STAFF" />
            </Form.Item>
            <Form.Item
              name="roleName"
              label="Tên vai trò"
              rules={[{ required: true, message: 'Nhập tên vai trò.' }]}
            >
              <Input placeholder="Ví dụ: Chuyên viên Nhân sự" />
            </Form.Item>
          </div>

          <Form.Item name="description" label="Mô tả">
            <Input.TextArea rows={2} placeholder="Mô tả phạm vi trách nhiệm của vai trò này..." />
          </Form.Item>

          <section className="space-y-3 rounded-2xl border border-slate-200 bg-slate-50/70 p-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h3 className="text-sm font-bold text-slate-800">
                  Ma trận quyền & phạm vi dữ liệu ({selectedSet.size}/{permissions.length} quyền)
                </h3>
                <p className="text-xs text-slate-500">
                  Chọn quyền theo nhóm nghiệp vụ và thiết lập phạm vi dữ liệu áp dụng tương ứng.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-3">
                <Input
                  allowClear
                  value={permSearch}
                  onChange={(e) => setPermSearch(e.target.value)}
                  prefix={<Search size={14} className="text-slate-400" />}
                  placeholder="Tìm quyền..."
                  className="w-52"
                />
                <label className="flex cursor-pointer items-center gap-2 text-xs font-medium text-slate-600">
                  <Switch size="small" checked={onlySelected} onChange={setOnlySelected} />
                  <span>Chỉ xem quyền đã chọn</span>
                </label>
              </div>
            </div>

            {permissionGroups.length === 0 ? (
              <div className="rounded-xl border border-dashed border-slate-300 bg-white py-8 text-center text-sm text-slate-400">
                Không có quyền nào khớp với bộ lọc hiện tại.
              </div>
            ) : (
              <div className="space-y-3">
                {permissionGroups.map((group) => {
                  const selectedInGroup = group.items.filter((item) => selectedSet.has(item.code)).length;
                  const allChecked = selectedInGroup === group.items.length && group.items.length > 0;
                  const indeterminate = selectedInGroup > 0 && selectedInGroup < group.items.length;

                  return (
                    <div key={group.label} className="overflow-hidden rounded-xl border border-slate-200 bg-white">
                      <div className="flex items-center justify-between border-b border-slate-100 bg-slate-50 px-4 py-2.5">
                        <Checkbox
                          checked={allChecked}
                          indeterminate={indeterminate}
                          onChange={(e) => toggleGroup(group.items, e.target.checked)}
                        >
                          <span className="text-xs font-bold uppercase tracking-wide text-slate-700">{group.label}</span>
                        </Checkbox>
                        <span className="text-xs font-medium text-slate-500">
                          {selectedInGroup}/{group.items.length}
                        </span>
                      </div>
                      <div className="divide-y divide-slate-100">
                        {group.items.map((item) => {
                          const isChecked = selectedSet.has(item.code);
                          return (
                            <div
                              key={item.code}
                              className={`flex flex-wrap items-center justify-between gap-2 px-4 py-2 transition ${
                                isChecked ? 'bg-indigo-50/30' : 'hover:bg-slate-50/70'
                              }`}
                            >
                              <Checkbox
                                checked={isChecked}
                                onChange={(e) => togglePermission(item.code, e.target.checked)}
                                className="flex-1"
                              >
                                <span className="text-sm text-slate-800">{item.displayName}</span>
                              </Checkbox>
                              <div className="w-48 shrink-0">
                                {isChecked ? (
                                  <Select
                                    size="small"
                                    className="w-full"
                                    value={scopeMap[item.code] || inferDefaultScope(item.code)}
                                    onChange={(val) => changeScope(item.code, val)}
                                    options={AUTHORIZATION_SCOPE_OPTIONS}
                                  />
                                ) : (
                                  <span className="block text-right text-xs text-slate-300">Chưa cấp</span>
                                )}
                              </div>
                            </div>
                          );
                        })}
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </section>
        </Form>
      </Drawer>
    </div>
  );
};
