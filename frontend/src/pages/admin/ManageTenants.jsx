import React, { useState, useEffect, useCallback } from 'react';
import {
  Landmark,
  Building2,
  Plus,
  Search,
  Lock,
  Unlock,
  CheckCircle2,
  AlertTriangle,
  RefreshCw,
  Edit2,
  Eye,
  Mail,
  ShieldCheck,
  User,
} from 'lucide-react';
import {
  Card,
  Table,
  Button,
  Input,
  Modal,
  Form,
  Tag,
  Space,
  Popconfirm,
  Tooltip,
  Row,
  Col,
  Descriptions,
  message,
} from 'antd';
import tenantManagementApi from '../../api/tenantManagementApi';
import { getTenantStatusLabel } from '../../utils/displayLabels';
import { useAuth } from '../../context/AuthContext';

export const ManageTenants = () => {
  const { isSuperAdmin, hasPermission } = useAuth();
  const canCreate = isSuperAdmin || hasPermission('tenant:create');
  const canUpdate = isSuperAdmin || hasPermission('tenant:update');
  const canUpdateStatus = isSuperAdmin || hasPermission('tenant:update_status');

  const [tenants, setTenants] = useState([]);
  const [loading, setLoading] = useState(false);
  const [totalElements, setTotalElements] = useState(0);
  const [currentPage, setCurrentPage] = useState(1);
  const [pageSize, setPageSize] = useState(10);
  const [searchKeyword, setSearchKeyword] = useState('');
  const [searchInput, setSearchInput] = useState('');

  // Modals
  const [createModalVisible, setCreateModalVisible] = useState(false);
  const [editModalVisible, setEditModalVisible] = useState(false);
  const [detailModalVisible, setDetailModalVisible] = useState(false);
  const [actionLoading, setActionLoading] = useState(false);
  const [selectedTenant, setSelectedTenant] = useState(null);

  // Forms
  const [createForm] = Form.useForm();
  const [editForm] = Form.useForm();

  // Load danh sách Tenants
  const fetchTenants = useCallback(async (page = 1, size = 10, search = '') => {
    setLoading(true);
    try {
      const response = await tenantManagementApi.getAllTenants({
        page: page - 1,
        size,
        search: search.trim() || undefined,
      });

      if (response && response.content) {
        setTenants(response.content);
        setTotalElements(response.totalElements || 0);
      } else if (Array.isArray(response)) {
        setTenants(response);
        setTotalElements(response.length);
      } else {
        setTenants([]);
        setTotalElements(0);
      }
    } catch (err) {
      const errorMsg = err.response?.data?.message || err.message || 'Không thể tải danh sách doanh nghiệp';
      message.error(errorMsg);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let isCancelled = false;
    const executeFetch = async () => {
      setLoading(true);
      try {
        const response = await tenantManagementApi.getAllTenants({
          page: currentPage - 1,
          size: pageSize,
          search: searchKeyword.trim() || undefined,
        });

        if (!isCancelled) {
          if (response && response.content) {
            setTenants(response.content);
            setTotalElements(response.totalElements || 0);
          } else if (Array.isArray(response)) {
            setTenants(response);
            setTotalElements(response.length);
          } else {
            setTenants([]);
            setTotalElements(0);
          }
        }
      } catch (err) {
        if (!isCancelled) {
          const errorMsg = err.response?.data?.message || err.message || 'Không thể tải danh sách doanh nghiệp';
          message.error(errorMsg);
        }
      } finally {
        if (!isCancelled) {
          setLoading(false);
        }
      }
    };

    executeFetch();

    return () => {
      isCancelled = true;
    };
  }, [currentPage, pageSize, searchKeyword]);

  // Tìm kiếm
  const handleSearch = () => {
    setCurrentPage(1);
    setSearchKeyword(searchInput);
  };

  const handleResetSearch = () => {
    setSearchInput('');
    setSearchKeyword('');
    setCurrentPage(1);
  };

  // KPI Metrics tính từ danh sách hiện tại hoặc tổng
  const activeCount = tenants.filter((t) => t.status === 'ACTIVE').length;
  const lockedCount = tenants.filter((t) => t.status === 'LOCKED').length;
  const inactiveCount = tenants.filter((t) => t.status === 'INACTIVE').length;

  // Xử lý tạo mới doanh nghiệp
  const handleCreateTenant = async (values) => {
    setActionLoading(true);
    try {
      const payload = {
        tenantCode: values.tenantCode.trim().toUpperCase(),
        tenantName: values.tenantName.trim(),
        adminEmail: values.adminEmail.trim().toLowerCase(),
        adminFullName: values.adminFullName.trim(),
        adminPassword: values.adminPassword ? values.adminPassword.trim() : undefined,
      };

      await tenantManagementApi.createTenant(payload);
      message.success(`Khởi tạo doanh nghiệp "${payload.tenantName}" thành công!`);
      setCreateModalVisible(false);
      createForm.resetFields();
      fetchTenants(currentPage, pageSize, searchKeyword);
    } catch (err) {
      const errorMsg = err.response?.data?.message || err.message || 'Lỗi khi khởi tạo doanh nghiệp';
      message.error(errorMsg);
    } finally {
      setActionLoading(false);
    }
  };

  // Xử lý cập nhật thông tin doanh nghiệp
  const handleUpdateTenant = async (values) => {
    if (!selectedTenant) return;
    setActionLoading(true);
    try {
      await tenantManagementApi.updateTenant(selectedTenant.id, {
        tenantName: values.tenantName.trim(),
      });
      message.success('Cập nhật thông tin doanh nghiệp thành công!');
      setEditModalVisible(false);
      fetchTenants(currentPage, pageSize, searchKeyword);
    } catch (err) {
      const errorMsg = err.response?.data?.message || err.message || 'Lỗi khi cập nhật doanh nghiệp';
      message.error(errorMsg);
    } finally {
      setActionLoading(false);
    }
  };

  // Xử lý đổi trạng thái (ACTIVE <-> LOCKED hoặc INACTIVE)
  const handleToggleStatus = async (record, targetStatus) => {
    try {
      await tenantManagementApi.updateTenantStatus(record.id, targetStatus);
      const actionName = targetStatus === 'ACTIVE' ? 'mở khóa / kích hoạt' : 'tạm khóa';
      message.success(`Đã ${actionName} doanh nghiệp "${record.tenantName}" thành công!`);
      fetchTenants(currentPage, pageSize, searchKeyword);
    } catch (err) {
      const errorMsg = err.response?.data?.message || err.message || 'Lỗi cập nhật trạng thái';
      message.error(errorMsg);
    }
  };

  // Xem chi tiết doanh nghiệp
  const handleViewDetail = async (record) => {
    try {
      const detail = await tenantManagementApi.getTenantById(record.id);
      setSelectedTenant(detail || record);
      setDetailModalVisible(true);
    } catch (err) {
      setSelectedTenant(record);
      setDetailModalVisible(true);
    }
  };

  // Mở modal sửa
  const handleOpenEdit = (record) => {
    setSelectedTenant(record);
    editForm.setFieldsValue({
      tenantCode: record.tenantCode,
      tenantName: record.tenantName,
    });
    setEditModalVisible(true);
  };

  // Render Tag trạng thái
  const renderStatusTag = (status) => {
    switch (status) {
      case 'ACTIVE':
        return (
          <Tag color="success" className="px-2.5 py-0.5 rounded-full font-medium flex-inline items-center gap-1">
            <CheckCircle2 size={12} className="inline mr-1" />
            {getTenantStatusLabel('ACTIVE')}
          </Tag>
        );
      case 'LOCKED':
        return (
          <Tag color="warning" className="px-2.5 py-0.5 rounded-full font-medium flex-inline items-center gap-1">
            <Lock size={12} className="inline mr-1" />
            {getTenantStatusLabel('LOCKED')}
          </Tag>
        );
      case 'INACTIVE':
        return (
          <Tag color="default" className="px-2.5 py-0.5 rounded-full font-medium flex-inline items-center gap-1">
            <AlertTriangle size={12} className="inline mr-1" />
            {getTenantStatusLabel('INACTIVE')}
          </Tag>
        );
      default:
        return <Tag>{status || 'Chưa xác định'}</Tag>;
    }
  };

  // Định nghĩa các cột Table
  const columns = [
    {
      title: 'Mã Doanh nghiệp',
      dataIndex: 'tenantCode',
      key: 'tenantCode',
      width: 170,
      render: (text) => (
        <span className="font-mono font-semibold text-indigo-700 bg-indigo-50 px-2 py-0.5 rounded border border-indigo-200">
          {text}
        </span>
      ),
    },
    {
      title: 'Tên Doanh nghiệp',
      dataIndex: 'tenantName',
      key: 'tenantName',
      render: (text, record) => (
        <div>
          <div className="font-semibold text-slate-800 text-sm">{text}</div>
          {record.adminEmail && (
            <div className="text-xs text-slate-500 flex items-center gap-1 mt-0.5">
              <Mail size={11} className="text-slate-400" />
              <span>{record.adminEmail}</span>
            </div>
          )}
        </div>
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      width: 160,
      align: 'center',
      render: (status) => renderStatusTag(status),
    },
    {
      title: 'Thao tác',
      key: 'action',
      width: 200,
      align: 'right',
      render: (_, record) => (
        <Space size="small">
          <Tooltip title="Xem thông tin chi tiết">
            <Button
              type="text"
              icon={<Eye size={16} className="text-slate-600 hover:text-indigo-600" />}
              onClick={() => handleViewDetail(record)}
            />
          </Tooltip>

          {canUpdate && (
            <Tooltip title="Chỉnh sửa tên doanh nghiệp">
              <Button
                type="text"
                icon={<Edit2 size={16} className="text-blue-600" />}
                onClick={() => handleOpenEdit(record)}
              />
            </Tooltip>
          )}

          {canUpdateStatus && (
            <>
              {record.status === 'ACTIVE' ? (
                <Popconfirm
                  title="Tạm khóa doanh nghiệp"
                  description={`Bạn có chắc muốn tạm khóa "${record.tenantName}"? Tất cả tài khoản thuộc doanh nghiệp này sẽ không thể đăng nhập.`}
                  onConfirm={() => handleToggleStatus(record, 'LOCKED')}
                  okText="Khóa ngay"
                  cancelText="Hủy"
                  okButtonProps={{ danger: true }}
                >
                  <Tooltip title="Tạm khóa doanh nghiệp">
                    <Button
                      type="text"
                      danger
                      icon={<Lock size={16} className="text-amber-600 hover:text-rose-600" />}
                    />
                  </Tooltip>
                </Popconfirm>
              ) : (
                <Popconfirm
                  title="Mở khóa doanh nghiệp"
                  description={`Kích hoạt lại doanh nghiệp "${record.tenantName}" để nhân sự tiếp tục làm việc?`}
                  onConfirm={() => handleToggleStatus(record, 'ACTIVE')}
                  okText="Mở khóa"
                  cancelText="Hủy"
                >
                  <Tooltip title="Kích hoạt / Mở khóa doanh nghiệp">
                    <Button
                      type="text"
                      icon={<Unlock size={16} className="text-emerald-600 hover:text-emerald-700" />}
                    />
                  </Tooltip>
                </Popconfirm>
              )}
            </>
          )}
        </Space>
      ),
    },
  ];

  return (
    <div className="p-6 max-w-7xl mx-auto space-y-6">
      {/* Tiêu đề & Action bar */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <div className="flex items-center gap-2.5">
            <div className="p-2 bg-indigo-50 text-indigo-700 rounded-lg">
              <Landmark size={24} />
            </div>
            <div>
              <h1 className="text-2xl font-bold text-slate-800 tracking-tight">
                Quản trị Doanh nghiệp (Multi-Tenants)
              </h1>
              <p className="text-sm text-slate-500 mt-0.5">
                Quản lý các tổ chức, khách hàng doanh nghiệp thuê nền tảng và kiểm soát vòng đời hệ thống
              </p>
            </div>
          </div>
        </div>

        <div className="flex items-center gap-2">
          <Button
            icon={<RefreshCw size={15} />}
            onClick={() => fetchTenants(currentPage, pageSize, searchKeyword)}
            loading={loading}
          >
            Làm mới
          </Button>

          {canCreate && (
            <Button
              type="primary"
              icon={<Plus size={16} />}
              onClick={() => {
                createForm.resetFields();
                setCreateModalVisible(true);
              }}
              className="bg-indigo-600 hover:bg-indigo-700 shadow-sm"
            >
              Khởi tạo Doanh nghiệp mới
            </Button>
          )}
        </div>
      </div>

      {/* KPI Cards Thống kê */}
      <Row gutter={[16, 16]}>
        <Col xs={24} sm={12} md={6}>
          <Card className="rounded-xl border-slate-200 shadow-sm hover:shadow transition">
            <div className="flex items-center justify-between">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wider text-slate-400">
                  Tổng Doanh Nghiệp
                </p>
                <p className="text-2xl font-bold text-slate-800 mt-1">
                  {totalElements}
                </p>
              </div>
              <div className="w-11 h-11 bg-indigo-50 text-indigo-600 rounded-xl flex items-center justify-center">
                <Building2 size={22} />
              </div>
            </div>
          </Card>
        </Col>

        <Col xs={24} sm={12} md={6}>
          <Card className="rounded-xl border-slate-200 shadow-sm hover:shadow transition">
            <div className="flex items-center justify-between">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wider text-emerald-600">
                  Đang hoạt động
                </p>
                <p className="text-2xl font-bold text-emerald-700 mt-1">
                  {activeCount}
                </p>
              </div>
              <div className="w-11 h-11 bg-emerald-50 text-emerald-600 rounded-xl flex items-center justify-center">
                <CheckCircle2 size={22} />
              </div>
            </div>
          </Card>
        </Col>

        <Col xs={24} sm={12} md={6}>
          <Card className="rounded-xl border-slate-200 shadow-sm hover:shadow transition">
            <div className="flex items-center justify-between">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wider text-amber-600">
                  Đã tạm khóa
                </p>
                <p className="text-2xl font-bold text-amber-700 mt-1">
                  {lockedCount}
                </p>
              </div>
              <div className="w-11 h-11 bg-amber-50 text-amber-600 rounded-xl flex items-center justify-center">
                <Lock size={22} />
              </div>
            </div>
          </Card>
        </Col>

        <Col xs={24} sm={12} md={6}>
          <Card className="rounded-xl border-slate-200 shadow-sm hover:shadow transition">
            <div className="flex items-center justify-between">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wider text-rose-500">
                  Ngừng kích hoạt
                </p>
                <p className="text-2xl font-bold text-rose-600 mt-1">
                  {inactiveCount}
                </p>
              </div>
              <div className="w-11 h-11 bg-rose-50 text-rose-500 rounded-xl flex items-center justify-center">
                <AlertTriangle size={22} />
              </div>
            </div>
          </Card>
        </Col>
      </Row>

      {/* Bộ lọc tìm kiếm & Danh sách bảng */}
      <Card className="rounded-xl border-slate-200 shadow-sm">
        <div className="mb-4 flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
          <div className="flex items-center gap-2 max-w-md w-full">
            <Input
              placeholder="Tìm kiếm theo mã hoặc tên doanh nghiệp..."
              prefix={<Search size={16} className="text-slate-400" />}
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              onPressEnter={handleSearch}
              allowClear
            />
            <Button onClick={handleSearch} type="primary" className="bg-slate-800 hover:bg-slate-900">
              Tìm
            </Button>
            {searchKeyword && (
              <Button onClick={handleResetSearch}>
                Đặt lại
              </Button>
            )}
          </div>
          <div className="text-xs text-slate-500">
            Hiển thị <strong>{tenants.length}</strong> / <strong>{totalElements}</strong> doanh nghiệp
          </div>
        </div>

        <Table
          columns={columns}
          dataSource={tenants}
          rowKey="id"
          loading={loading}
          scroll={{ x: 800 }}
          pagination={{
            current: currentPage,
            pageSize,
            total: totalElements,
            showSizeChanger: true,
            pageSizeOptions: ['10', '20', '50', '100'],
            onChange: (page, size) => {
              setCurrentPage(page);
              setPageSize(size);
            },
          }}
          className="border border-slate-100 rounded-lg overflow-hidden"
        />
      </Card>

      {/* Modal 1: Khởi tạo Doanh nghiệp mới */}
      <Modal
        title={
          <div className="flex items-center gap-2 text-indigo-700">
            <Building2 size={20} />
            <span>Khởi tạo Doanh nghiệp Mới & Thiết lập Quản trị viên</span>
          </div>
        }
        open={createModalVisible}
        onCancel={() => !actionLoading && setCreateModalVisible(false)}
        footer={null}
        destroyOnClose
        width={560}
      >
        <Form
          form={createForm}
          layout="vertical"
          onFinish={handleCreateTenant}
          className="mt-4"
          initialValues={{
            adminPassword: 'Admin@123',
          }}
        >
          <div className="bg-slate-50 p-3.5 rounded-lg border border-slate-200 mb-4 space-y-1">
            <div className="text-xs font-semibold text-slate-700 uppercase tracking-wide">
              Thông tin Tổ chức Doanh nghiệp
            </div>
            <p className="text-xs text-slate-500">
              Mã doanh nghiệp là định danh duy nhất (Schema / Tenant Identifier) không thể thay đổi sau khi tạo.
            </p>
          </div>

          <Form.Item
            label="Mã Doanh nghiệp (Tenant Code)"
            name="tenantCode"
            rules={[
              { required: true, message: 'Vui lòng nhập mã doanh nghiệp' },
              { min: 2, max: 50, message: 'Mã doanh nghiệp phải từ 2 đến 50 ký tự' },
              {
                pattern: /^[A-Za-z0-9_-]+$/,
                message: 'Mã doanh nghiệp chỉ được chứa chữ cái, số, dấu gạch nối và gạch dưới',
              },
            ]}
          >
            <Input
              placeholder="VD: TECH_CORP, VINFAST, VNG..."
              className="font-mono uppercase"
              onChange={(e) => {
                createForm.setFieldValue('tenantCode', e.target.value.toUpperCase());
              }}
            />
          </Form.Item>

          <Form.Item
            label="Tên Doanh nghiệp"
            name="tenantName"
            rules={[
              { required: true, message: 'Vui lòng nhập tên doanh nghiệp' },
              { min: 2, max: 255, message: 'Tên doanh nghiệp phải từ 2 đến 255 ký tự' },
            ]}
          >
            <Input placeholder="VD: Tập đoàn Công nghệ ABC" />
          </Form.Item>

          <div className="bg-slate-50 p-3.5 rounded-lg border border-slate-200 my-4 space-y-1">
            <div className="text-xs font-semibold text-slate-700 uppercase tracking-wide">
              Tài khoản Quản trị viên ban đầu (Tenant Admin)
            </div>
            <p className="text-xs text-slate-500">
              Hệ thống sẽ tự động gán vai trò ROLE_ADMIN cùng mã nhân viên quản trị đầu tiên cho doanh nghiệp.
            </p>
          </div>

          <Form.Item
            label="Họ và tên Quản trị viên"
            name="adminFullName"
            rules={[{ required: true, message: 'Vui lòng nhập họ và tên Quản trị viên' }]}
          >
            <Input prefix={<User size={15} className="text-slate-400" />} placeholder="VD: Nguyễn Văn Quản Trị" />
          </Form.Item>

          <Form.Item
            label="Email Quản trị viên"
            name="adminEmail"
            rules={[
              { required: true, message: 'Vui lòng nhập email Quản trị viên' },
              { type: 'email', message: 'Email không đúng định dạng hợp lệ' },
            ]}
          >
            <Input prefix={<Mail size={15} className="text-slate-400" />} placeholder="VD: admin@techcorp.com" />
          </Form.Item>

          <Form.Item
            label="Mật khẩu ban đầu"
            name="adminPassword"
            tooltip="Mặc định là Admin@123 nếu để trống. Quản trị viên sẽ được yêu cầu đổi mật khẩu ở lần đăng nhập đầu tiên."
            rules={[{ min: 6, message: 'Mật khẩu phải từ 6 ký tự trở lên' }]}
          >
            <Input.Password placeholder="Admin@123" />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2 border-t border-slate-100">
            <Button onClick={() => setCreateModalVisible(false)} disabled={actionLoading}>
              Hủy
            </Button>
            <Button
              type="primary"
              htmlType="submit"
              loading={actionLoading}
              className="bg-indigo-600 hover:bg-indigo-700"
            >
              Xác nhận khởi tạo
            </Button>
          </div>
        </Form>
      </Modal>

      {/* Modal 2: Chỉnh sửa Doanh nghiệp */}
      <Modal
        title={
          <div className="flex items-center gap-2 text-slate-800">
            <Edit2 size={18} className="text-blue-600" />
            <span>Chỉnh sửa Thông tin Doanh nghiệp</span>
          </div>
        }
        open={editModalVisible}
        onCancel={() => !actionLoading && setEditModalVisible(false)}
        footer={null}
        destroyOnClose
        width={500}
      >
        <Form form={editForm} layout="vertical" onFinish={handleUpdateTenant} className="mt-4">
          <Form.Item label="Mã Doanh nghiệp" name="tenantCode">
            <Input disabled className="font-mono bg-slate-50" />
          </Form.Item>

          <Form.Item
            label="Tên Doanh nghiệp"
            name="tenantName"
            rules={[
              { required: true, message: 'Vui lòng nhập tên doanh nghiệp' },
              { min: 2, max: 255, message: 'Tên doanh nghiệp phải từ 2 đến 255 ký tự' },
            ]}
          >
            <Input placeholder="Nhập tên doanh nghiệp mới..." />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2 border-t border-slate-100">
            <Button onClick={() => setEditModalVisible(false)} disabled={actionLoading}>
              Hủy
            </Button>
            <Button type="primary" htmlType="submit" loading={actionLoading}>
              Lưu thay đổi
            </Button>
          </div>
        </Form>
      </Modal>

      {/* Modal 3: Chi tiết Doanh nghiệp */}
      <Modal
        title={
          <div className="flex items-center gap-2 text-slate-800">
            <ShieldCheck size={20} className="text-indigo-600" />
            <span>Chi tiết Hồ sơ Doanh nghiệp</span>
          </div>
        }
        open={detailModalVisible}
        onCancel={() => setDetailModalVisible(false)}
        footer={[
          <Button key="close" type="primary" onClick={() => setDetailModalVisible(false)}>
            Đóng
          </Button>,
        ]}
        width={600}
      >
        {selectedTenant && (
          <div className="mt-4 space-y-4">
            <Descriptions bordered column={1} size="small">
              <Descriptions.Item label="ID Định danh">
                <span className="font-mono text-slate-700">{selectedTenant.id}</span>
              </Descriptions.Item>
              <Descriptions.Item label="Mã Doanh nghiệp">
                <span className="font-mono font-bold text-indigo-700 bg-indigo-50 px-2 py-0.5 rounded">
                  {selectedTenant.tenantCode}
                </span>
              </Descriptions.Item>
              <Descriptions.Item label="Tên Doanh nghiệp">
                <span className="font-semibold text-slate-800">{selectedTenant.tenantName}</span>
              </Descriptions.Item>
              <Descriptions.Item label="Trạng thái">
                {renderStatusTag(selectedTenant.status)}
              </Descriptions.Item>
              <Descriptions.Item label="Họ tên Quản trị viên">
                <span className="text-slate-800 font-medium">
                  {selectedTenant.adminFullName || '—'}
                </span>
              </Descriptions.Item>
              <Descriptions.Item label="Email Quản trị viên">
                <span className="text-slate-700 font-mono text-xs">
                  {selectedTenant.adminEmail || '—'}
                </span>
              </Descriptions.Item>
            </Descriptions>
          </div>
        )}
      </Modal>
    </div>
  );
};

export default ManageTenants;
