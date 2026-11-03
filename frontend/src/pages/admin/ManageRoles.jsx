import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { App as AntdApp, Button, Form, Input, Modal, Popconfirm, Select, Table, Tag } from 'antd';
import { Plus, RefreshCw, Shield } from 'lucide-react';
import rbacApi from '../../api/rbacApi';
import { AUTHORIZATION_SCOPE_OPTIONS } from '../../utils/displayLabels';

export const ManageRoles = () => {
  const { message } = AntdApp.useApp();
  const [form] = Form.useForm();
  const [roles, setRoles] = useState([]);
  const [permissions, setPermissions] = useState([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [error, setError] = useState('');
  const selectedPermissionCodes = Form.useWatch('permissionCodes', form) || [];

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [roleData, permissionData] = await Promise.all([rbacApi.getRoles(), rbacApi.getAllPermissions()]);
      setRoles(Array.isArray(roleData) ? roleData : []);
      setPermissions(Array.isArray(permissionData) ? permissionData : []);
    } catch {
      setError('Không thể tải vai trò và danh mục quyền. Vui lòng thử lại.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const permissionNames = useMemo(() => new Map(permissions.map((item) => [item.code, item.name])), [permissions]);
  const openCreate = () => {
    setEditing(null);
    form.resetFields();
    setModalOpen(true);
  };
  const openEdit = (role) => {
    setEditing(role);
    form.setFieldsValue({ roleCode: role.roleCode, roleName: role.roleName, description: role.description, permissionCodes: role.permissionCodes || [], permissionScopeTypes: role.permissionScopeTypes || {} });
    setModalOpen(true);
  };
  const save = async (values) => {
    setSaving(true);
    try {
      const request = { ...values, permissionScopeTypes: Object.fromEntries((values.permissionCodes || []).map((code) => [code, values.permissionScopeTypes?.[code]])) };
      if (editing) await rbacApi.updateRole(editing.id, request);
      else await rbacApi.createRole(request);
      message.success(editing ? 'Đã cập nhật vai trò.' : 'Đã tạo vai trò.');
      setModalOpen(false);
      await load();
    } catch {
      message.error('Không thể lưu vai trò. Vui lòng kiểm tra dữ liệu và thử lại.');
    } finally {
      setSaving(false);
    }
  };
  const remove = async (role) => {
    try {
      await rbacApi.deleteRole(role.id);
      message.success('Đã xóa vai trò.');
      await load();
    } catch {
      message.error('Không thể xóa vai trò này.');
    }
  };

  return <div className="space-y-5 pb-10">
    <header className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-5">
      <div><h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><Shield size={22} className="text-indigo-600" />Quản lý vai trò</h1><p className="mt-1 text-sm text-slate-500">Thiết lập vai trò tùy chỉnh và các quyền được cấp theo vai trò.</p></div>
      <div className="flex gap-2"><Button icon={<RefreshCw size={16} />} onClick={load} loading={loading}>Làm mới</Button><Button type="primary" icon={<Plus size={16} />} onClick={openCreate}>Thêm vai trò</Button></div>
    </header>
    {error && <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">{error}</p>}
    <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white"><Table rowKey="id" loading={loading} dataSource={roles} pagination={{ pageSize: 10 }} scroll={{ x: 650 }} columns={[
      { title: 'Vai trò', dataIndex: 'roleName', render: (name, role) => <span className="font-medium" title={role.description || name}>{name || 'Chưa xác định'}</span> },
      { title: 'Loại', dataIndex: 'isSystemDefault', render: (value) => <Tag color={value ? 'blue' : 'green'}>{value ? 'Mặc định' : 'Tùy chỉnh'}</Tag> },
      { title: 'Quyền', dataIndex: 'permissionCodes', render: (codes) => <span title={(codes || []).map((code) => permissionNames.get(code) || 'Chưa xác định').join(', ')}>{(codes || []).length} quyền</span> },
      { title: 'Thao tác', render: (_, role) => role.isSystemDefault ? '—' : <div className="flex gap-3"><button type="button" onClick={() => openEdit(role)} className="font-medium text-indigo-700 hover:underline">Sửa</button><Popconfirm title="Xóa vai trò này?" onConfirm={() => remove(role)}><button type="button" className="font-medium text-rose-700 hover:underline">Xóa</button></Popconfirm></div> },
    ]} /></div>
    <Modal title={editing ? 'Sửa vai trò' : 'Thêm vai trò'} open={modalOpen} onCancel={() => setModalOpen(false)} onOk={() => form.submit()} confirmLoading={saving} okText="Lưu" cancelText="Hủy" destroyOnHidden>
      <Form form={form} layout="vertical" onFinish={save} className="pt-3">
        <Form.Item name="roleCode" label="Mã vai trò" rules={[{ required: true, message: 'Nhập mã vai trò.' }]}><Input disabled={Boolean(editing)} placeholder="Mã dùng cho cấu hình" /></Form.Item>
        <Form.Item name="roleName" label="Tên vai trò" rules={[{ required: true, message: 'Nhập tên vai trò.' }]}><Input /></Form.Item>
        <Form.Item name="description" label="Mô tả"><Input.TextArea rows={2} /></Form.Item>
        <Form.Item name="permissionCodes" label="Quyền được cấp" initialValue={[]}><Select mode="multiple" showSearch optionFilterProp="label" options={permissions.map((item) => ({ value: item.code, label: item.name || 'Chưa xác định' }))} placeholder="Chọn quyền" /></Form.Item>
        {selectedPermissionCodes.length > 0 && <section className="space-y-3 rounded-xl border border-slate-200 p-3"><h3 className="text-sm font-semibold text-slate-700">Phạm vi dữ liệu cho từng quyền</h3>{selectedPermissionCodes.map((code) => {
          const permission = permissions.find((item) => item.code === code);
          return <Form.Item key={code} name={['permissionScopeTypes', code]} label={permission?.name || 'Chưa xác định'} rules={[{ required: true, message: 'Chọn phạm vi dữ liệu.' }]}><Select options={AUTHORIZATION_SCOPE_OPTIONS} placeholder="Chọn phạm vi" /></Form.Item>;
        })}</section>}
      </Form>
    </Modal>
  </div>;
};
