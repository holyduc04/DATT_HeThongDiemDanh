import React, { useCallback, useEffect, useState } from 'react';
import { Alert, App, Button, Card, DatePicker, Empty, Form, Input, Modal, Popconfirm, Select, Space, Switch, Table, Tag, Typography } from 'antd';
import dayjs from 'dayjs';
import { FileText, Plus, ShieldCheck } from 'lucide-react';
import { policyApi } from '../../api/policyApi';
import { useAuth } from '../../context/AuthContext';
import { getPolicyVisibilityLabel } from '../../utils/displayLabels';

const { Text, Title } = Typography;

export const EmployeePolicies = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const [form] = Form.useForm();
  const [policies, setPolicies] = useState([]);
  const [permissionOptions, setPermissionOptions] = useState([]);
  const [departmentOptions, setDepartmentOptions] = useState([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(null);
  const [modalOpen, setModalOpen] = useState(false);
  const visibility = Form.useWatch('visibility', form);
  const canManage = hasPermission('policy:manage') || hasPermission('system:config');

  const loadPolicies = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      setPolicies(await policyApi.list() || []);
    } catch {
      setPolicies([]);
      setError('Không tải được danh sách chính sách trong phạm vi tài khoản được xem.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { loadPolicies(); }, [loadPolicies]);

  const openCreate = () => {
    setEditing(null);
    form.resetFields();
    form.setFieldsValue({ visibility: 'PRIVATE', active: true });
    setModalOpen(true);
  };

  const openEdit = (policy) => {
    setEditing(policy);
    form.setFieldsValue({
      ...policy,
      active: policy.active,
      effectiveFrom: policy.effectiveFrom ? dayjs(policy.effectiveFrom) : null,
      effectiveTo: policy.effectiveTo ? dayjs(policy.effectiveTo) : null,
    });
    setModalOpen(true);
  };

  const save = async (values) => {
    setSaving(true);
    try {
      const payload = {
        ...values,
        effectiveFrom: values.effectiveFrom?.format('YYYY-MM-DD') || null,
        effectiveTo: values.effectiveTo?.format('YYYY-MM-DD') || null,
        requiredPermission: values.visibility === 'PRIVATE' ? values.requiredPermission : null,
        departmentId: values.visibility === 'PRIVATE' ? values.departmentId || null : null,
      };
      if (editing) await policyApi.update(editing.id, payload);
      else await policyApi.create(payload);
      message.success(editing ? 'Đã cập nhật chính sách.' : 'Đã tạo chính sách.');
      setModalOpen(false);
      await loadPolicies();
    } catch (saveError) {
      message.error(saveError.response?.data?.message || 'Không lưu được chính sách. Vui lòng kiểm tra dữ liệu và quyền thao tác.');
    } finally {
      setSaving(false);
    }
  };

  const openManagement = async () => {
    try {
      const [permissions, departments] = await Promise.all([
        policyApi.getPermissionOptions(),
        policyApi.getDepartmentOptions(),
      ]);
      setPermissionOptions(permissions || []);
      setDepartmentOptions(departments || []);
    } catch {
      message.error('Không tải được danh mục phạm vi phân quyền.');
    }
  };

  const deactivate = async (id) => {
    try {
      await policyApi.deactivate(id);
      message.success('Đã ngừng áp dụng chính sách.');
      await loadPolicies();
    } catch {
      message.error('Không ngừng được chính sách.');
    }
  };

  const columns = [
    { title: 'Chính sách', dataIndex: 'title', key: 'title', render: (value) => <Text strong title={value}>{value}</Text> },
    { title: 'Nhóm', dataIndex: 'category', key: 'category', render: (value) => <Text title={value}>{value}</Text> },
    { title: 'Tóm tắt', dataIndex: 'summary', key: 'summary', render: (value) => <Text ellipsis={{ tooltip: value || '' }}>{value || '—'}</Text> },
    { title: 'Hiển thị', dataIndex: 'visibility', key: 'visibility', render: (value) => <Tag color={value === 'PUBLIC' ? 'green' : 'gold'}>{getPolicyVisibilityLabel(value)}</Tag> },
    ...(canManage ? [{ title: 'Thao tác', key: 'actions', render: (_, policy) => <Space><Button size="small" onClick={() => openEdit(policy)}>Sửa</Button><Popconfirm title="Ngừng áp dụng chính sách này?" onConfirm={() => deactivate(policy.id)}><Button size="small" danger>Ngừng</Button></Popconfirm></Space> }] : []),
  ];

  return <div className="mx-auto max-w-6xl space-y-5 p-4 sm:p-6">
    <div className="flex flex-wrap items-start justify-between gap-4">
      <div><Title level={2} className="!mb-1">Chính sách và quy chế</Title><Text type="secondary">Chỉ hiển thị nội dung công khai hoặc chính sách mà tài khoản có quyền xem.</Text></div>
      {canManage && <Button type="primary" icon={<Plus size={16} />} onClick={() => { openCreate(); openManagement(); }}>Tạo chính sách</Button>}
    </div>
    {error && <Alert type="error" showIcon message={error} />}
    {policies.length === 0 && !loading ? <Card><Empty image={<FileText size={36} className="text-slate-300" />} description="Chưa có chính sách khả dụng" /></Card> : <Table rowKey="id" loading={loading} columns={columns} dataSource={policies} pagination={{ pageSize: 10, showSizeChanger: false }} expandable={{ expandedRowRender: (policy) => <div className="whitespace-pre-wrap break-words text-slate-700" aria-label={`Nội dung ${policy.title}`}>{policy.content}</div> }} />}
    {canManage && <Card size="small" className="border-indigo-100"><Space><ShieldCheck size={17} className="text-indigo-600" /><Text type="secondary">Chính sách riêng chỉ hiện khi tài khoản có quyền yêu cầu; nếu giới hạn phòng ban, chỉ thành viên phòng ban đó được xem.</Text></Space></Card>}
    <Modal title={editing ? 'Cập nhật chính sách' : 'Tạo chính sách'} open={modalOpen} onCancel={() => setModalOpen(false)} onOk={() => form.submit()} confirmLoading={saving} okText="Lưu" cancelText="Hủy" destroyOnHidden width={720}>
      <Form form={form} layout="vertical" onFinish={save}>
        <Form.Item name="title" label="Tên chính sách" rules={[{ required: true, whitespace: true }]}><Input maxLength={200} showCount /></Form.Item>
        <Form.Item name="category" label="Nhóm chính sách" rules={[{ required: true, whitespace: true }]}><Input maxLength={80} placeholder="Ví dụ: Phúc lợi, Chấm công, Kỹ thuật" /></Form.Item>
        <Form.Item name="summary" label="Tóm tắt"><Input.TextArea rows={2} maxLength={500} showCount /></Form.Item>
        <Form.Item name="content" label="Nội dung" rules={[{ required: true, whitespace: true }]}><Input.TextArea rows={8} /></Form.Item>
        <div className="grid gap-4 sm:grid-cols-2">
          <Form.Item name="visibility" label="Phạm vi hiển thị" rules={[{ required: true }]}><Select options={[{ value: 'PUBLIC', label: getPolicyVisibilityLabel('PUBLIC') }, { value: 'PRIVATE', label: getPolicyVisibilityLabel('PRIVATE') }]} /></Form.Item>
          <Form.Item name="active" label="Đang áp dụng" valuePropName="checked"><Switch checkedChildren="Có" unCheckedChildren="Không" /></Form.Item>
        </div>
        {visibility === 'PRIVATE' && <>
          <Form.Item name="requiredPermission" label="Quyền cần có để xem" rules={[{ required: true, message: 'Chọn quyền được phép xem chính sách này.' }]}>
            <Select showSearch optionFilterProp="label" options={permissionOptions.map((option) => ({ value: option.code, label: option.name }))} placeholder="Chọn quyền" />
          </Form.Item>
          <Form.Item name="departmentId" label="Giới hạn phòng ban (không bắt buộc)">
            <Select allowClear showSearch optionFilterProp="label" options={departmentOptions.map((option) => ({ value: option.id, label: option.name }))} placeholder="Để trống nếu áp dụng cho mọi người có quyền" />
          </Form.Item>
        </>}
        <div className="grid gap-4 sm:grid-cols-2">
          <Form.Item name="effectiveFrom" label="Có hiệu lực từ"><DatePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>
          <Form.Item name="effectiveTo" label="Có hiệu lực đến"><DatePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>
        </div>
      </Form>
    </Modal>
  </div>;
};

export default EmployeePolicies;
