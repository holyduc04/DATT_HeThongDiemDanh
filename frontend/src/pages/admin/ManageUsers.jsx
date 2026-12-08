import React, { useState, useEffect, useCallback } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { userApi } from '../../api/userApi';
import { organizationApi } from '../../api/organizationApi';
import rbacApi from '../../api/rbacApi';
import {
  Users,
  UserPlus,
  Search,
  KeyRound,
  Edit2,
  Trash2,
  RefreshCw,
  AlertTriangle,
  BadgeDollarSign,
  Shield,
} from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { Modal, Form, Input, Select, App, Popconfirm, Tooltip, Pagination, Tag } from 'antd';
import { getAccountStatusLabel, cleanVietnameseText, GENDER_OPTIONS } from '../../utils/displayLabels';

export const ManageUsers = () => {
  const { message } = App.useApp();
  const location = useLocation();
  const { hasPermission } = useAuth();
  const canCreateUser = hasPermission('user:create') || hasPermission('user:onboard');
  const canUpdateUser = hasPermission('user:update');
  const canDeleteUser = hasPermission('user:delete');
  const canResetPassword = hasPermission('user:reset_password');
  const canManageRoles = hasPermission('role:manage');
  const canOpenCompensation = (hasPermission('contract:salary_read') || hasPermission('contract:salary_propose') || hasPermission('salary:change_approve') || hasPermission('insurance:enrollment_manage') || hasPermission('insurance:declaration_approve'));
  const [users, setUsers] = useState([]);
  const [currentPage, setCurrentPage] = useState(1);
  const [pageSize, setPageSize] = useState(15);
  const [totalUsers, setTotalUsers] = useState(0);
  const [branches, setBranches] = useState([]);
  const [availableDepartments, setAvailableDepartments] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [searchQuery, setSearchQuery] = useState('');
  const [deptFilter, setDeptFilter] = useState('ALL');
  const [branchFilter, setBranchFilter] = useState('ALL');
  const navigate = useNavigate();

  // Modal Edit User
  const [editModalOpen, setEditModalOpen] = useState(false);
  const [editingUser, setEditingUser] = useState(null);

  // Modal Phân vai trò
  const [roleModalOpen, setRoleModalOpen] = useState(false);
  const [roleTargetUser, setRoleTargetUser] = useState(null);
  const [availableRoles, setAvailableRoles] = useState([]);
  const [selectedRoleId, setSelectedRoleId] = useState(null);
  const [selectedRoleLevel, setSelectedRoleLevel] = useState(undefined);
  const [loadingRoles, setLoadingRoles] = useState(false);
  const [savingRoles, setSavingRoles] = useState(false);

  const selectedRoleObj = availableRoles.find((r) => r.id === selectedRoleId);

  const handleOpenRoleModal = async (u) => {
    setRoleTargetUser(u);
    setRoleModalOpen(true);
    let roleList = availableRoles;
    if (roleList.length === 0) {
      setLoadingRoles(true);
      try {
        const res = await rbacApi.getRoles();
        const activeRoleCodes = new Set(['ROLE_INTERN', 'ROLE_EMPLOYEE', 'ROLE_STAFF', 'ROLE_MANAGER', 'ROLE_DIRECTOR', 'ROLE_ADMIN']);
        roleList = Array.isArray(res) ? res.filter((role) => activeRoleCodes.has(role.roleCode)) : [];
        setAvailableRoles(roleList);
      } catch {
        message.error('Không thể tải danh sách vai trò.');
      } finally {
        setLoadingRoles(false);
      }
    }
    const existingCodes = new Set([
      ...(Array.isArray(u.roles) ? u.roles : []),
      ...(u.role ? [u.role] : []),
    ]);
    const matchedIds = Array.isArray(u.roleIds) && u.roleIds.length > 0
      ? u.roleIds
      : roleList.filter((r) => existingCodes.has(r.roleCode)).map((r) => r.id);
    const initialRoleId = matchedIds[0] ?? null;
    setSelectedRoleId(initialRoleId);
    const matchedRole = roleList.find((r) => r.id === initialRoleId);
    setSelectedRoleLevel(matchedRole?.roleCode === 'ROLE_DIRECTOR' ? (u.roleLevel ?? 1) : undefined);
  };

  const handleSaveUserRoles = async () => {
    if (!roleTargetUser) return;
    if (!selectedRoleId) {
      message.warning('Vui lòng chọn một vai trò.');
      return;
    }
    setSavingRoles(true);
    try {
      const roleLevelPayload = selectedRoleObj?.roleCode === 'ROLE_DIRECTOR' ? selectedRoleLevel : undefined;
      await rbacApi.assignUserRoles(roleTargetUser.id, [selectedRoleId], roleLevelPayload);
      message.success(`Đã cập nhật vai trò cho ${cleanVietnameseText(roleTargetUser.fullName)}.`);
      setRoleModalOpen(false);
      loadData();
    } catch (err) {
      message.error(err?.response?.data?.message || 'Không thể cập nhật vai trò.');
    } finally {
      setSavingRoles(false);
    }
  };
  const [modalDepartments, setModalDepartments] = useState([]);
  const [loadingModalDepts, setLoadingModalDepts] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [editForm] = Form.useForm();

  const loadModalDepartments = async (branchId) => {
    setLoadingModalDepts(true);
    try {
      const catalog = await organizationApi.getCatalog();
      setModalDepartments((catalog.departments || []).filter((dept) => !branchId || dept.branchId === Number(branchId)));
    } catch (err) {
      console.error('Lỗi tải phòng ban cho modal edit:', err);
      setModalDepartments([]);
    } finally {
      setLoadingModalDepts(false);
    }
  };

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const params = {
        page: currentPage - 1,
        size: pageSize,
      };
      if (searchQuery.trim()) {
        params.search = searchQuery.trim();
      }
      if (branchFilter !== 'ALL') {
        params.branchId = Number(branchFilter);
      }
      if (deptFilter !== 'ALL') {
        const foundDept = availableDepartments.find((d) => d.departmentName === deptFilter || String(d.id) === String(deptFilter));
        if (foundDept) {
          params.departmentId = foundDept.id;
        }
      }

      const [uRes, catalog] = await Promise.all([
        userApi.getUsersPaged(params),
        organizationApi.getCatalog().catch(() => ({ branches: [], departments: [] })),
      ]);

      if (uRes && uRes.content) {
        setUsers(uRes.content || []);
        setTotalUsers(uRes.totalElements || 0);
      } else if (Array.isArray(uRes)) {
        setUsers(uRes);
        setTotalUsers(uRes.length);
      } else {
        setUsers([]);
        setTotalUsers(0);
      }
      setBranches(catalog.branches || []);
    } catch (err) {
      console.error('Lỗi tải danh sách nhân viên:', err);
      setLoadError('Không thể tải danh sách nhân viên. Vui lòng thử lại.');
      message.error('Không thể tải danh sách nhân viên!');
    } finally {
      setLoading(false);
    }
  }, [currentPage, pageSize, searchQuery, branchFilter, deptFilter, availableDepartments, message]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  // Tải danh sách phòng ban khi chọn chi nhánh
  useEffect(() => {
    const fetchBranchDepts = async () => {
      try {
        const catalog = await organizationApi.getCatalog();
        setAvailableDepartments((catalog.departments || []).filter((dept) => branchFilter === 'ALL' || dept.branchId === Number(branchFilter)));
      } catch {
        setAvailableDepartments([]);
      }
    };
    fetchBranchDepts();
    setDeptFilter('ALL');
    setCurrentPage(1);
  }, [branchFilter]);

  const handleEditClick = (user) => {
    setEditingUser(user);
    const bId = user.branchId || (user.branch ? user.branch.id : null);
    editForm.setFieldsValue({
      fullName: user.fullName,
      email: user.email,
      personalEmail: user.personalEmail,
      phoneNumber: user.phoneNumber,
      citizenId: user.citizenId,
      gender: user.gender,
      branchId: bId,
      departmentId: user.departmentId,
      department: user.department,
    });
    if (bId) {
      loadModalDepartments(bId);
    } else {
      setModalDepartments([]);
    }
    setEditModalOpen(true);
  };

  const handleEditSubmit = async (values) => {
    setSubmitting(true);
    try {
      const selectedDept = modalDepartments.find((d) => d.id === values.departmentId);
      // Không gửi role/jobTitle: OpenAPI `User` không yêu cầu và đây là dữ liệu kỹ thuật (IL-010).
      const payload = {
        fullName: values.fullName?.trim(),
        email: values.email?.trim()?.toLowerCase(),
        personalEmail: values.personalEmail?.trim()?.toLowerCase() || null,
        phoneNumber: values.phoneNumber?.trim() || null,
        citizenId: values.citizenId?.trim() || null,
        gender: values.gender || null,
        department: selectedDept ? selectedDept.departmentName : values.department,
        departmentEntity: values.departmentId ? { id: values.departmentId } : null,
        branch: values.branchId ? { id: values.branchId } : null,
      };
      await userApi.updateUser(editingUser.id, payload);
      message.success('Cập nhật thông tin nhân viên thành công!');
      setEditModalOpen(false);
      loadData();
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Cập nhật thất bại!');
    } finally {
      setSubmitting(false);
    }
  };

  const handleResetPassword = async (id) => {
    try {
      await userApi.resetPassword(id);
      message.success('Đã đặt lại mật khẩu về mặc định (123456) và yêu cầu đổi pass lần đầu!');
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không thể đặt lại mật khẩu!');
    }
  };

  const handleDeleteUser = async (id) => {
    try {
      await userApi.deleteUser(id);
      message.success('Đã vô hiệu hóa tài khoản nhân viên!');
      loadData();
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Thao tác thất bại!');
    }
  };

  // Danh sách phòng ban phục vụ bộ lọc
  const departments = [
    'ALL',
    ...(availableDepartments.length > 0
      ? availableDepartments.map((d) => d.departmentName)
      : Array.from(new Set(users.map((u) => u.department).filter(Boolean)))),
  ];

  const filteredUsers = users;

  return (
    <div className="space-y-6 pb-12">
      {/* Top Controls */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <Users className="text-indigo-600" size={22} />
            <span>Quản Lý Hồ Sơ Nhân Sự</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Tổng số: <strong>{totalUsers}</strong> nhân sự trong toàn hệ thống.
          </p>
        </div>

        {canCreateUser && (
          <div className="flex flex-wrap gap-2">
            <button
              onClick={() => navigate('/manager/users/add')}
              className="inline-flex items-center gap-2 px-4 py-2.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
            >
              <UserPlus size={16} />
              <span>Thêm Nhân Viên Mới</span>
            </button>
          </div>
        )}
      </div>

      {/* Filter Bar */}
      <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex flex-col sm:flex-row gap-3">
        <div className="relative flex-1">
          <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-slate-400">
            <Search size={16} aria-hidden="true" />
          </div>
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Tìm theo tên, email hoặc mã nhân viên..."
            aria-label="Tìm kiếm nhân viên"
            className="block w-full pl-9 pr-3 py-2 bg-slate-50 border border-slate-200 rounded-lg text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500"
          />
        </div>

        <div className="sm:w-52">
          <Select
            value={branchFilter}
            onChange={setBranchFilter}
            className="w-full"
            aria-label="Lọc theo chi nhánh"
            options={[
              { label: 'Tất cả chi nhánh', value: 'ALL' },
              ...branches.map((b) => ({
                label: b.branchName,
                value: String(b.id),
              })),
            ]}
          />
        </div>

        <div className="sm:w-52">
          <Select
            value={deptFilter}
            onChange={setDeptFilter}
            className="w-full"
            aria-label="Lọc theo phòng ban"
            onOpenChange={(open) => {
              if (open && availableDepartments.length === 0) {
                organizationApi.getCatalog().then((catalog) => setAvailableDepartments((catalog.departments || []).filter((dept) => branchFilter === 'ALL' || dept.branchId === Number(branchFilter)))).catch(() => setAvailableDepartments([]));
              }
            }}
            options={departments.map((d) => ({
              label: d === 'ALL' ? 'Tất cả phòng ban' : d,
              value: d,
            }))}
          />
        </div>
      </div>

      {loadError && (
        <div
          role="alert"
          className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-red-50 rounded-xl border border-red-200"
        >
          <div className="flex items-start gap-2.5 text-red-800 text-xs">
            <AlertTriangle size={16} className="text-red-500 shrink-0 mt-0.5" />
            <span>{loadError}</span>
          </div>
          <button
            type="button"
            onClick={loadData}
            className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-red-300 rounded-lg text-xs font-semibold text-red-700 hover:bg-red-100 transition"
          >
            <RefreshCw size={13} /> Thử lại
          </button>
        </div>
      )}

      {/* User Table */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden w-full max-w-full">
        <div className="overflow-x-auto w-full max-w-full">
          <table className="w-full min-w-[760px] text-left text-xs">
            <thead className="sticky top-0 z-10 bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
              <tr>
                <th className="w-[30%] py-3 px-3 sm:px-4 whitespace-nowrap">Nhân viên</th>
                <th className="w-[20%] py-3 px-3 sm:px-4 whitespace-nowrap">Chi nhánh</th>
                <th className="w-[20%] py-3 px-3 sm:px-4 whitespace-nowrap">Phòng ban</th>
                <th className="w-[14%] py-3 px-3 sm:px-4 text-center whitespace-nowrap">Trạng thái</th>
                <th className="w-[16%] py-3 px-3 sm:px-4 text-right whitespace-nowrap">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading && users.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    <span className="inline-flex items-center gap-2">
                      <RefreshCw size={14} className="animate-spin" /> Đang tải danh sách nhân viên...
                    </span>
                  </td>
                </tr>
              ) : filteredUsers.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    {loadError ? 'Không tải được danh sách nhân viên. Vui lòng thử lại.' : 'Không tìm thấy nhân viên nào phù hợp.'}
                  </td>
                </tr>
              ) : (
                filteredUsers.map((u) => (
                  <tr key={u.id} className="hover:bg-slate-50/80 transition">
                    <td className="py-3 px-3 sm:px-4 min-w-0">
                      <div className="flex items-center gap-2">
                        {u.avatarPath ? (
                          <img
                            src={u.avatarPath}
                            alt={`Ảnh đại diện của ${cleanVietnameseText(u.fullName) || 'nhân viên'}`}
                            className="w-7 h-7 rounded-full object-cover border border-slate-200 flex-shrink-0"
                          />
                        ) : (
                          <div className="w-7 h-7 rounded-full bg-slate-200 flex items-center justify-center text-slate-600 font-bold text-xs flex-shrink-0">
                            {u.fullName ? cleanVietnameseText(u.fullName).charAt(0).toUpperCase() : 'U'}
                          </div>
                        )}
                        <div className="min-w-0">
                          <div className="font-semibold text-slate-900 text-xs truncate max-w-[140px] xl:max-w-none" title={cleanVietnameseText(u.fullName)}>
                            {cleanVietnameseText(u.fullName)}
                          </div>
                          <div className="text-[10px] text-slate-400 truncate max-w-[140px] xl:max-w-none" title={u.email}>
                            {u.email}
                          </div>
                          <div className="flex items-center gap-1 mt-0.5">
                            {u.hasFaceEnrolled ? (
                              <span className="inline-flex items-center text-[9px] font-medium text-emerald-700 bg-emerald-50 px-1.5 py-0.2 rounded">
                                Đã đăng ký khuôn mặt
                              </span>
                            ) : (
                              <span className="inline-flex items-center text-[9px] font-medium text-amber-700 bg-amber-50 px-1.5 py-0.2 rounded">
                                Chưa đăng ký khuôn mặt
                              </span>
                            )}
                          </div>
                        </div>
                      </div>
                    </td>
                    <td className="py-3 px-3 sm:px-4 min-w-0">
                      <div className="font-medium text-slate-800 text-xs truncate" title={cleanVietnameseText(u.branchName) || 'Chưa liên kết'}>
                        {cleanVietnameseText(u.branchName) || 'Chưa liên kết'}
                      </div>
                    </td>
                    <td className="py-3 px-3 sm:px-4 min-w-0">
                      <div className="text-slate-700 text-xs truncate" title={cleanVietnameseText(u.department) || 'Chưa xếp'}>
                        {cleanVietnameseText(u.department) || 'Chưa xếp'}
                      </div>
                    </td>
                    <td className="py-3 px-3 sm:px-4 text-center whitespace-nowrap">
                      <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-medium ${
                        u.status === 'ACTIVE' ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'
                      }`}>
                        {getAccountStatusLabel(u.status)}
                      </span>
                    </td>
                    <td className="py-3 px-3 sm:px-4 text-right whitespace-nowrap">
                      {canUpdateUser || canDeleteUser || canResetPassword || canOpenCompensation || canManageRoles ? (
                        <div className="flex items-center justify-end gap-1">
                          {canOpenCompensation && (
                            <Tooltip title="Lương và chế độ">
                              <button
                                type="button"
                                onClick={() => navigate('/manager/compensation', { state: { employee: { id: u.id, fullName: u.fullName } } })}
                                aria-label={`Xem lương và chế độ của ${u.fullName || 'nhân viên'}`}
                                className="p-1 hover:bg-indigo-50 text-slate-500 hover:text-indigo-600 rounded transition"
                              >
                                <BadgeDollarSign size={13} />
                              </button>
                            </Tooltip>
                          )}
                          {canManageRoles && (
                            <Tooltip title="Phân vai trò">
                              <button
                                type="button"
                                onClick={() => handleOpenRoleModal(u)}
                                aria-label={`Phân vai trò cho ${u.fullName || 'nhân viên'}`}
                                className="p-1 hover:bg-indigo-50 text-slate-500 hover:text-indigo-600 rounded transition"
                              >
                                <Shield size={13} />
                              </button>
                            </Tooltip>
                          )}
                          {canUpdateUser && (
                            <Tooltip title="Chỉnh sửa thông tin">
                              <button
                                type="button"
                                onClick={() => handleEditClick(u)}
                                aria-label={`Chỉnh sửa thông tin ${u.fullName || 'nhân viên'}`}
                                className="p-1 hover:bg-slate-100 text-slate-500 hover:text-indigo-600 rounded transition"
                              >
                                <Edit2 size={13} />
                              </button>
                            </Tooltip>
                          )}
                          {canResetPassword && (
                            <Popconfirm
                              title="Đặt lại mật khẩu?"
                              description="Mật khẩu sẽ về 123456 và bắt buộc đổi pass khi đăng nhập."
                              onConfirm={() => handleResetPassword(u.id)}
                              okText="Đồng ý"
                              cancelText="Hủy"
                            >
                              <Tooltip title="Đặt lại mật khẩu">
                                <button
                                  type="button"
                                  aria-label={`Đặt lại mật khẩu cho ${u.fullName || 'nhân viên'}`}
                                  className="p-1 hover:bg-amber-50 text-slate-400 hover:text-amber-600 rounded transition"
                                >
                                  <KeyRound size={13} />
                                </button>
                              </Tooltip>
                            </Popconfirm>
                          )}
                          {canDeleteUser && (
                            <Popconfirm
                              title="Khóa tài khoản?"
                              description="Nhân viên này sẽ không thể đăng nhập hoặc điểm danh."
                              onConfirm={() => handleDeleteUser(u.id)}
                              okText="Khóa"
                              cancelText="Hủy"
                            >
                              <Tooltip title="Khóa tài khoản">
                                <button
                                  type="button"
                                  aria-label={`Khóa tài khoản ${u.fullName || 'nhân viên'}`}
                                  className="p-1 hover:bg-red-50 text-slate-400 hover:text-red-600 rounded transition"
                                >
                                  <Trash2 size={13} />
                                </button>
                              </Tooltip>
                            </Popconfirm>
                          )}
                        </div>
                      ) : (
                        <span className="text-[11px] text-slate-400 italic">Chỉ xem</span>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        {/* Footer Phân Trang Server-Side */}
        <div className="flex flex-col sm:flex-row items-center justify-between gap-3 p-4 bg-slate-50 border-t border-slate-200">
          <div className="text-xs text-slate-500">
            Hiển thị <strong>{users.length > 0 ? (currentPage - 1) * pageSize + 1 : 0}</strong> -{' '}
            <strong>{Math.min(currentPage * pageSize, totalUsers)}</strong> trên tổng số{' '}
            <strong>{totalUsers}</strong> nhân sự
          </div>
          <Pagination
            current={currentPage}
            pageSize={pageSize}
            total={totalUsers}
            showSizeChanger
            pageSizeOptions={['10', '15', '20', '50']}
            onChange={(p, size) => {
              setCurrentPage(p);
              setPageSize(size);
            }}
            size="small"
          />
        </div>
      </div>

      {/* Modal Chỉnh sửa nhân viên */}
      <Modal
        title="Chỉnh Sửa Thông Tin Nhân Viên"
        open={editModalOpen}
        onCancel={() => setEditModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={editForm} layout="vertical" onFinish={handleEditSubmit} className="mt-4">
          <Form.Item
            name="fullName"
            label="Họ và tên"
            rules={[{ required: true, message: 'Vui lòng nhập họ tên!' }]}
          >
            <Input />
          </Form.Item>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Form.Item
              name="email"
              label="Email công vụ"
              rules={[{ required: true, type: 'email', message: 'Vui lòng nhập email hợp lệ!' }]}
            >
              <Input />
            </Form.Item>

            <Form.Item
              name="personalEmail"
              label="Email cá nhân"
              rules={[{ type: 'email', message: 'Email không hợp lệ!' }]}
            >
              <Input placeholder="nguyenvana@gmail.com" />
            </Form.Item>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Form.Item
              name="citizenId"
              label="Số CCCD"
              rules={[{ pattern: /^[0-9]{9,12}$/, message: '9-12 chữ số' }]}
            >
              <Input placeholder="001201012345" maxLength={12} />
            </Form.Item>

            <Form.Item
              name="phoneNumber"
              label="Số điện thoại"
              rules={[{ pattern: /^[0-9]{10,11}$/, message: '10-11 chữ số' }]}
            >
              <Input placeholder="0912345678" maxLength={11} />
            </Form.Item>

            <Form.Item
              name="gender"
              label="Giới tính"
            >
              <Select placeholder="Giới tính" options={GENDER_OPTIONS} allowClear />
            </Form.Item>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Form.Item
              name="branchId"
              label="Chi nhánh làm việc"
              rules={[{ required: true, message: 'Vui lòng chọn chi nhánh!' }]}
            >
              <Select
                placeholder="Chọn chi nhánh"
                onChange={(val) => {
                  editForm.setFieldsValue({ departmentId: null });
                  loadModalDepartments(val);
                }}
              >
                {branches.map((b) => (
                  <Select.Option key={b.id} value={b.id}>
                    {b.branchName}
                  </Select.Option>
                ))}
              </Select>
            </Form.Item>

            <Form.Item
              name="departmentId"
              label="Phòng ban"
              rules={[{ required: true, message: 'Vui lòng chọn phòng ban!' }]}
            >
              <Select
                placeholder={loadingModalDepts ? 'Đang tải phòng ban...' : 'Chọn phòng ban'}
                loading={loadingModalDepts}
                onOpenChange={(open) => {
                  if (open && modalDepartments.length === 0) {
                    loadModalDepartments(editForm.getFieldValue('branchId'));
                  }
                }}
                options={modalDepartments.map((d) => ({
                  value: d.id,
                  label: d.departmentName,
                }))}
              />
            </Form.Item>
          </div>


          <div className="flex justify-end gap-2 pt-3 border-t border-slate-100">
            <button
              type="button"
              onClick={() => setEditModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {submitting ? 'Đang lưu...' : 'Lưu thay đổi'}
            </button>
          </div>
        </Form>
      </Modal>

      <Modal
        title={
          <div className="flex items-center gap-2 text-slate-800">
            <Shield size={18} className="text-indigo-600" />
            <span>Phân vai trò: {cleanVietnameseText(roleTargetUser?.fullName || '')}</span>
          </div>
        }
        open={roleModalOpen}
        onCancel={() => setRoleModalOpen(false)}
        onOk={handleSaveUserRoles}
        confirmLoading={savingRoles}
        okText="Lưu vai trò"
        cancelText="Hủy"
        destroyOnClose
      >
        <div className="space-y-3 py-2">
          <p className="text-xs text-slate-500">
            Chọn một vai trò hệ thống cho nhân sự này. Hệ thống sẽ tự động cấp lại quyền hiệu lực theo vai trò và miền phòng ban.
          </p>
          <Select
            className="w-full"
            loading={loadingRoles}
            value={selectedRoleId}
            onChange={(val) => {
              setSelectedRoleId(val);
              const picked = availableRoles.find((r) => r.id === val);
              setSelectedRoleLevel(picked?.roleCode === 'ROLE_DIRECTOR' ? 1 : undefined);
            }}
            placeholder="Chọn vai trò..."
            optionFilterProp="label"
            options={availableRoles.map((r) => ({
              value: r.id,
              label: r.roleName || r.roleCode,
            }))}
            optionRender={(opt) => {
              const roleItem = availableRoles.find((r) => r.id === opt.value);
              return (
                <div className="flex items-center justify-between gap-2">
                  <span className="font-medium text-slate-800">{opt.label}</span>
                  {roleItem && (
                    <Tag color={roleItem.isSystemDefault ? 'blue' : 'green'} className="m-0 text-[10px]">
                      {roleItem.isSystemDefault ? 'Mặc định' : 'Tùy chỉnh'}
                    </Tag>
                  )}
                </div>
              );
            }}
          />
          {selectedRoleObj?.roleCode === 'ROLE_DIRECTOR' && (
            <div className="space-y-1">
              <label className="block text-xs font-medium text-slate-700">Cấp bậc Giám đốc</label>
              <Select
                className="w-full"
                value={selectedRoleLevel}
                onChange={setSelectedRoleLevel}
                options={[
                  { value: 1, label: 'Giám đốc chi nhánh (miền Kinh doanh)' },
                  { value: 2, label: 'Tổng Giám đốc (miền Ban Giám đốc)' },
                ]}
              />
            </div>
          )}
        </div>
      </Modal>
    </div>
  );
};
