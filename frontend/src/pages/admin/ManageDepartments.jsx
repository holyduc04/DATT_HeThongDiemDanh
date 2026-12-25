import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { useSearchParams } from 'react-router-dom';
import { departmentApi } from '../../api/departmentApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { branchApi } from '../../api/branchApi';
import { userApi } from '../../api/userApi';
import { organizationApi } from '../../api/organizationApi';
import { getAccountStatusLabel, getRoleLabel, ACCOUNT_STATUS_OPTIONS } from '../../utils/displayLabels';
import {
  Network,
  Plus,
  Search,
  Edit2,
  Trash2,
  Users,
  UserCheck,
  Building2,
  RefreshCw,
  AlertTriangle,
} from 'lucide-react';
import {
  Modal,
  Form,
  Input,
  Select,
  App,
  Popconfirm,
  Tooltip,
} from 'antd';
import { useAuth } from '../../context/AuthContext';

export const ManageDepartments = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const canWriteOrg = hasPermission('org:write');
  const canApproveStructure = hasPermission('org:structure_approve');
  const canReadUsers = hasPermission('user:read');
  const [searchParams, setSearchParams] = useSearchParams();
  const initialBranchId = searchParams.get('branchId') || 'ALL';

  const [departments, setDepartments] = useState([]);
  const [branches, setBranches] = useState([]);
  const [users, setUsers] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');

  // Bộ lọc
  const [searchQuery, setSearchQuery] = useState('');
  const [branchFilter, setBranchFilter] = useState(initialBranchId);
  const [statusFilter, setStatusFilter] = useState('ALL');

  // Modal Thêm / Chỉnh sửa
  const [modalOpen, setModalOpen] = useState(false);
  const [editingDept, setEditingDept] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();

  // Modal Xem danh sách nhân viên
  const [membersModalOpen, setMembersModalOpen] = useState(false);
  const [selectedDeptForMembers, setSelectedDeptForMembers] = useState(null);
  const [membersList, setMembersList] = useState([]);
  const [loadingMembers, setLoadingMembers] = useState(false);

  // Modal Bổ nhiệm nhanh trưởng phòng
  const [assignModalOpen, setAssignModalOpen] = useState(false);
  const [selectedDeptForAssign, setSelectedDeptForAssign] = useState(null);
  const [assignUserId, setAssignUserId] = useState(null);
  const [submittingAssign, setSubmittingAssign] = useState(false);

  // Tải dữ liệu ban đầu
  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      if (!canWriteOrg) {
        const catalog = await organizationApi.getCatalog();
        const catalogBranches = catalog?.branches || [];
        const branchNames = new Map(catalogBranches.map((branch) => [branch.id, branch.branchName]));
        setBranches(catalogBranches);
        setDepartments((catalog?.departments || []).map((dept) => ({
          ...dept,
          branchName: branchNames.get(dept.branchId) || '',
        })));
        setUsers([]);
        return;
      }
      const [deptRes, branchRes, userRes] = await Promise.all([
        departmentApi.getAllDepartments(false),
        branchApi.getAllBranches(false),
        canReadUsers ? userApi.getAllUsers().catch(() => []) : Promise.resolve([]),
      ]);
      setDepartments(deptRes || []);
      setBranches(branchRes || []);
      setUsers(userRes || []);
    } catch (err) {
      const msg = getErrorMessage(err, UI_MESSAGES.organization.loadDepartmentsFailed);
      setLoadError(msg);
      message.error(msg);
    } finally {
      setLoading(false);
    }
  }, [canWriteOrg, canReadUsers, message]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  // Đồng bộ search param URL nếu có
  const handleBranchFilterChange = (val) => {
    setBranchFilter(val);
    if (val === 'ALL') {
      setSearchParams({}, { replace: true });
    } else {
      setSearchParams({ branchId: val }, { replace: true });
    }
  };

  // Mở modal thêm mới
  const handleCreateClick = () => {
    setEditingDept(null);
    form.resetFields();
    form.setFieldsValue({
      status: 'ACTIVE',
      branchId: branchFilter !== 'ALL' ? Number(branchFilter) : (branches[0]?.id || null),
    });
    setModalOpen(true);
  };

  // Mở modal chỉnh sửa
  const handleEditClick = (dept) => {
    setEditingDept(dept);
    form.setFieldsValue({
      departmentCode: dept.departmentCode,
      departmentName: dept.departmentName,
      description: dept.description || '',
      branchId: dept.branchId,
      managerId: dept.managerId || null,
      status: dept.status || 'ACTIVE',
    });
    setModalOpen(true);
  };

  // Lưu thông tin phòng ban
  const handleSubmit = async (values) => {
    setSubmitting(true);
    try {
      const payload = {
        departmentCode: values.departmentCode?.trim().toUpperCase(),
        departmentName: values.departmentName?.trim(),
        description: values.description?.trim() || null,
        branchId: values.branchId,
        ...(editingDept && canApproveStructure ? { managerId: values.managerId || null } : {}),
        status: values.status,
      };

      if (editingDept) {
        await departmentApi.updateDepartment(editingDept.id, payload);
        message.success('Cập nhật thông tin phòng ban thành công!');
      } else {
        await departmentApi.createDepartment(payload);
        message.success('Tạo mới phòng ban thành công!');
      }
      setModalOpen(false);
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.organization.saveDepartmentFailed));
    } finally {
      setSubmitting(false);
    }
  };

  // Vô hiệu hóa phòng ban
  const handleDelete = async (id) => {
    try {
      await departmentApi.deleteDepartment(id);
      message.success('Đã vô hiệu hóa phòng ban thành công!');
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.organization.deleteDepartmentFailed));
    }
  };

  // Xem danh sách nhân viên trong phòng ban
  const handleViewMembers = async (dept) => {
    if (!canWriteOrg || !canReadUsers) return;
    setSelectedDeptForMembers(dept);
    setMembersModalOpen(true);
    setLoadingMembers(true);
    try {
      const res = await departmentApi.getDepartmentMembers(dept.id);
      setMembersList(res || []);
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.organization.loadDepartmentMembersFailed));
    } finally {
      setLoadingMembers(false);
    }
  };

  // Mở modal bổ nhiệm nhanh trưởng phòng
  const handleOpenAssignModal = (dept) => {
    setSelectedDeptForAssign(dept);
    setAssignUserId(dept.managerId || null);
    setAssignModalOpen(true);
  };

  // Thực hiện bổ nhiệm trưởng phòng
  const handleAssignManager = async () => {
    if (!selectedDeptForAssign || !assignUserId) {
      message.warning('Vui lòng chọn nhân sự trực thuộc phòng ban để bổ nhiệm!');
      return;
    }
    setSubmittingAssign(true);
    try {
      await departmentApi.assignManager(selectedDeptForAssign.id, assignUserId);
      message.success(
        `Bổ nhiệm trưởng phòng ban "${selectedDeptForAssign.departmentName}" thành công!`
      );
      setAssignModalOpen(false);
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.organization.assignManagerFailed));
    } finally {
      setSubmittingAssign(false);
    }
  };

  const handleUnassignManager = async () => {
    if (!selectedDeptForAssign) return;
    setSubmittingAssign(true);
    try {
      await departmentApi.unassignManager(selectedDeptForAssign.id);
      message.success(`Đã miễn nhiệm trưởng phòng ban "${selectedDeptForAssign.departmentName}".`);
      setAssignModalOpen(false);
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể gỡ trưởng phòng ban.'));
    } finally {
      setSubmittingAssign(false);
    }
  };

  // Chỉ lấy nhân sự ACTIVE trực thuộc chính phòng ban đó, không phải thực tập sinh/admin và chưa quản lý phòng ban khác
  const getEligibleManagers = useCallback((dept) => {
    if (!dept?.id) return [];
    const managedByOtherDept = new Set(
      departments
        .filter((d) => d.status === 'ACTIVE' && Number(d.id) !== Number(dept.id) && d.managerId != null)
        .map((d) => Number(d.managerId)),
    );
    const isGeneral = String(dept.domain || '').toUpperCase() === 'GENERAL';
    return users.filter((u) => {
      const uDeptId = u.departmentId ?? u.departmentEntity?.id ?? null;
      if (uDeptId == null || Number(uDeptId) !== Number(dept.id)) return false;
      if (u.status !== 'ACTIVE') return false;
      const role = String(u.role || '').toUpperCase();
      if (role === 'ROLE_INTERN' || role === 'ROLE_ADMIN') return false;
      if (isGeneral && role !== 'ROLE_DIRECTOR') return false;
      if (managedByOtherDept.has(Number(u.id))) return false;
      return true;
    });
  }, [users, departments]);

  const modalCandidates = useMemo(
    () => (editingDept ? getEligibleManagers(editingDept) : []),
    [editingDept, getEligibleManagers],
  );

  const assignCandidates = useMemo(
    () => (selectedDeptForAssign ? getEligibleManagers(selectedDeptForAssign) : []),
    [selectedDeptForAssign, getEligibleManagers],
  );

  const selectedAssignCandidate = useMemo(
    () => assignCandidates.find((u) => Number(u.id) === Number(assignUserId)) || null,
    [assignCandidates, assignUserId],
  );

  // Lọc danh sách phòng ban hiển thị
  const filteredDepartments = useMemo(() => {
    return departments.filter((d) => {
      // Lọc theo chi nhánh
      if (branchFilter !== 'ALL' && String(d.branchId) !== String(branchFilter)) {
        return false;
      }
      // Lọc theo trạng thái
      if (statusFilter !== 'ALL' && d.status !== statusFilter) {
        return false;
      }
      // Tìm kiếm theo từ khóa
      if (searchQuery.trim()) {
        const q = searchQuery.toLowerCase().trim();
        const matchCode = d.departmentCode?.toLowerCase().includes(q);
        const matchName = d.departmentName?.toLowerCase().includes(q);
        const matchBranch = d.branchName?.toLowerCase().includes(q);
        const matchManager = d.managerName?.toLowerCase().includes(q);
        if (!matchCode && !matchName && !matchBranch && !matchManager) {
          return false;
        }
      }
      return true;
    });
  }, [departments, branchFilter, statusFilter, searchQuery]);

  if (!canWriteOrg) {
    const departmentNames = new Map(departments.map((dept) => [dept.id, dept.departmentName]));
    return (
      <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5">
        <div className="flex items-center justify-between gap-3">
          <h2 className="text-xl font-bold text-slate-800">Cơ cấu phòng ban</h2>
          <button type="button" onClick={loadData} disabled={loading} className="rounded-lg bg-slate-100 px-3 py-2 text-xs font-semibold text-slate-700">Làm mới</button>
        </div>
        <input
          type="search"
          value={searchQuery}
          onChange={(event) => setSearchQuery(event.target.value)}
          placeholder="Tìm theo tên phòng ban hoặc chi nhánh"
          aria-label="Tìm kiếm phòng ban"
          className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm"
        />
        <select
          value={branchFilter}
          onChange={(event) => handleBranchFilterChange(event.target.value)}
          aria-label="Lọc theo chi nhánh"
          className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm"
        >
          <option value="ALL">Tất cả chi nhánh</option>
          {branches.map((branch) => <option key={branch.id} value={String(branch.id)}>{branch.branchName}</option>)}
        </select>
        {loadError && <p className="text-sm text-rose-600">{loadError}</p>}
        {loading ? <p className="text-sm text-slate-500">Đang tải danh mục tổ chức...</p> : filteredDepartments.length === 0 ? (
          <p className="text-sm text-slate-500">Không có phòng ban phù hợp.</p>
        ) : (
          <ul className="divide-y divide-slate-100 text-sm">
            {filteredDepartments.map((dept) => (
              <li key={dept.id} className="py-3">
                <div className="font-medium text-slate-800" title={dept.departmentName}>{dept.departmentName}</div>
                <div className="text-slate-500">{dept.branchName || 'Chưa liên kết'}</div>
                {dept.parentId && <div className="text-slate-500">Trực thuộc: {departmentNames.get(dept.parentId) || 'Chưa xác định'}</div>}
              </li>
            ))}
          </ul>
        )}
      </div>
    );
  }

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <Network className="text-indigo-600" size={22} />
            <span>Cơ Cấu Phòng Ban & Đơn Vị</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Quản trị danh mục phòng ban, trực thuộc đơn vị cơ sở, bổ nhiệm trưởng phòng và phân bổ nhân sự.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={loadData}
            disabled={loading}
            className="p-2 border border-slate-200 hover:bg-slate-50 text-slate-600 rounded-lg text-xs font-medium transition flex items-center gap-1.5"
            title="Làm mới dữ liệu"
          >
            <RefreshCw size={15} className={loading ? 'animate-spin' : ''} />
            <span className="hidden sm:inline">Làm mới</span>
          </button>
          {canWriteOrg && (
            <button
              type="button"
              onClick={handleCreateClick}
              className="bg-indigo-600 hover:bg-indigo-700 text-white px-3.5 py-2 rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5 transition"
            >
              <Plus size={16} />
              <span>Thêm phòng ban mới</span>
            </button>
          )}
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

      {/* Thanh bộ lọc & Tìm kiếm */}
      <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-xs flex flex-col sm:flex-row gap-3">
        <div className="flex-1 relative">
          <Search className="absolute left-3 top-2.5 text-slate-400" size={16} aria-hidden="true" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Tìm theo tên, mã phòng ban hoặc trưởng phòng..."
            aria-label="Tìm kiếm phòng ban"
            className="block w-full pl-9 pr-3 py-2 bg-slate-50 border border-slate-200 rounded-lg text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500"
          />
        </div>

        <div className="sm:w-60">
          <Select
            value={branchFilter}
            onChange={handleBranchFilterChange}
            className="w-full"
            aria-label="Lọc theo đơn vị / chi nhánh"
            options={[
              { label: 'Tất cả đơn vị / Chi nhánh', value: 'ALL' },
              ...branches.map((b) => ({
                label: b.branchName,
                value: String(b.id),
              })),
            ]}
          />
        </div>

        <div className="sm:w-44">
          <Select
            value={statusFilter}
            onChange={setStatusFilter}
            className="w-full"
            aria-label="Lọc theo trạng thái"
            options={[{ label: 'Tất cả trạng thái', value: 'ALL' }, ...ACCOUNT_STATUS_OPTIONS]}
          />
        </div>
      </div>

      {/* Bảng danh sách phòng ban - Co giãn 100% không cuộn ngang */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden w-full max-w-full">
        <div className="overflow-x-auto w-full max-w-full">
          <table className="w-full min-w-[800px] text-left text-xs">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                <th className="w-[22%] py-3 px-3 whitespace-nowrap">Tên phòng ban</th>
                <th className="w-[20%] py-3 px-3 whitespace-nowrap">Đơn vị trực thuộc</th>
                <th className="w-[18%] py-3 px-3 whitespace-nowrap">Trưởng phòng</th>
                <th className="w-[10%] py-3 px-3 text-center whitespace-nowrap">Nhân sự</th>
                <th className="w-[8%] py-3 px-3 text-center whitespace-nowrap">Trạng thái</th>
                <th className="w-[10%] py-3 px-3 text-right whitespace-nowrap">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading && departments.length === 0 ? (
                <tr>
                  <td colSpan={6} className="py-8 text-center text-slate-400">
                    <span className="inline-flex items-center gap-2">
                      <RefreshCw size={14} className="animate-spin" /> Đang tải danh mục phòng ban...
                    </span>
                  </td>
                </tr>
              ) : loadError && filteredDepartments.length === 0 ? (
                <tr>
                  <td colSpan={6} className="py-8 text-center text-slate-400">
                    Không tải được danh mục phòng ban. Vui lòng thử lại.
                  </td>
                </tr>
              ) : filteredDepartments.length === 0 ? (
                <tr>
                  <td colSpan={6} className="py-8 text-center text-slate-400">
                    Không tìm thấy phòng ban nào phù hợp điều kiện lọc.
                  </td>
                </tr>
              ) : (
                filteredDepartments.map((dept) => (
                  <tr key={dept.id} className="hover:bg-slate-50/80 transition">
                    {/* Mã phòng ban */}

                    {/* Tên phòng ban */}
                    <td className="py-3 px-3 min-w-0">
                      <div className="font-semibold text-slate-900 text-xs">
                        {dept.departmentName}
                      </div>
                      {dept.description && (
                        <div className="text-[11px] text-slate-500 truncate mt-0.5 max-w-xs" title={dept.description}>
                          {dept.description}
                        </div>
                      )}
                    </td>

                    {/* Đơn vị / Chi nhánh trực thuộc */}
                    <td className="py-3 px-3 min-w-0">
                      <div className="text-slate-800 font-medium truncate" title={dept.branchName || 'Chưa liên kết'}>
                        {dept.branchName || 'Chưa liên kết'}
                      </div>
                    </td>

                    {/* Trưởng phòng */}
                    <td className="py-3 px-3 min-w-0">
                      {dept.managerName ? (
                        <div>
                          <div className="font-medium text-slate-800 truncate" title={dept.managerName}>
                            {dept.managerName}
                          </div>
                          {dept.managerEmail && (
                            <div className="text-[10px] text-slate-400 truncate" title={dept.managerEmail}>
                              {dept.managerEmail}
                            </div>
                          )}
                        </div>
                      ) : (
                        <span className="text-slate-400 italic text-[11px]">Chưa bổ nhiệm</span>
                      )}
                    </td>

                    {/* Nhân sự */}
                    <td className="py-3 px-3 text-center whitespace-nowrap">
                      {canReadUsers ? <Tooltip title="Nhấn để xem danh sách nhân sự trực thuộc">
                        <button
                          type="button"
                          onClick={() => handleViewMembers(dept)}
                          aria-label={`Xem ${dept.memberCount || 0} nhân sự trực thuộc ${dept.departmentName || ''}`}
                          className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700 hover:bg-indigo-100 font-medium text-xs transition cursor-pointer"
                        >
                          <Users size={12} aria-hidden="true" />
                          <span>{dept.memberCount || 0}</span>
                        </button>
                      </Tooltip> : <span className="text-slate-400">—</span>}
                    </td>

                    {/* Trạng thái (Dấu chấm màu tròn + Tooltip) */}
                    <td className="py-3 px-3 text-center whitespace-nowrap">
                      <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-medium ${
                        dept.status === 'ACTIVE' ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'
                      }`}>
                        {getAccountStatusLabel(dept.status)}
                      </span>
                    </td>

                    {/* Thao tác */}
                    <td className="py-3 px-3 text-right whitespace-nowrap">
                      {canWriteOrg ? (
                        <div className="flex items-center justify-end gap-1">
                          {canApproveStructure && (
                            <Tooltip title="Bổ nhiệm / Thay đổi trưởng phòng">
                              <button
                                type="button"
                                onClick={() => handleOpenAssignModal(dept)}
                                aria-label={`Bổ nhiệm trưởng phòng cho ${dept.departmentName || ''}`}
                                className="p-1.5 text-slate-500 hover:text-indigo-600 hover:bg-indigo-50 rounded transition"
                              >
                                <UserCheck size={14} />
                              </button>
                            </Tooltip>
                          )}

                          <Tooltip title="Chỉnh sửa thông tin phòng ban">
                            <button
                              type="button"
                              onClick={() => handleEditClick(dept)}
                              aria-label={`Chỉnh sửa phòng ban ${dept.departmentName || ''}`}
                              className="p-1.5 text-slate-500 hover:text-indigo-600 hover:bg-indigo-50 rounded transition"
                            >
                              <Edit2 size={14} />
                            </button>
                          </Tooltip>

                          <Popconfirm
                            title="Vô hiệu hóa phòng ban"
                            description="Bạn có chắc chắn muốn chuyển phòng ban này sang trạng thái Tạm ngừng?"
                            onConfirm={() => handleDelete(dept.id)}
                            okText="Xác nhận"
                            cancelText="Hủy"
                            okButtonProps={{ danger: true }}
                          >
                            <Tooltip title="Vô hiệu hóa phòng ban">
                              <button
                                type="button"
                                aria-label={`Vô hiệu hóa phòng ban ${dept.departmentName || ''}`}
                                className="p-1.5 text-slate-400 hover:text-rose-600 hover:bg-rose-50 rounded transition"
                              >
                                <Trash2 size={14} />
                              </button>
                            </Tooltip>
                          </Popconfirm>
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
      </div>

      {/* Modal Thêm mới / Chỉnh sửa phòng ban */}
      <Modal
        title={
          <div className="font-bold text-slate-800 text-base flex items-center gap-2">
            <Building2 className="text-indigo-600" size={18} />
            <span>{editingDept ? 'Chỉnh Sửa Thông Tin Phòng Ban' : 'Thêm Mới Phòng Ban'}</span>
          </div>
        }
        open={modalOpen}
        onCancel={() => setModalOpen(false)}
        footer={null}
        destroyOnHidden
        width={560}
      >
        <Form
          form={form}
          layout="vertical"
          onFinish={handleSubmit}
          className="mt-4 space-y-3"
        >
          <Form.Item
            name="branchId"
            label={<span className="text-xs font-semibold text-slate-700">Đơn vị / Chi nhánh trực thuộc</span>}
            rules={[{ required: true, message: 'Vui lòng chọn đơn vị / chi nhánh trực thuộc' }]}
          >
            <Select
              placeholder="Chọn đơn vị / chi nhánh"
              options={branches.map((b) => ({
                label: b.branchName,
                value: b.id,
              }))}
            />
          </Form.Item>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Form.Item
              name="departmentCode"
              label={<span className="text-xs font-semibold text-slate-700">Mã phòng ban</span>}
              rules={[
                { required: true, message: 'Vui lòng nhập mã phòng ban' },
                { max: 50, message: 'Tối đa 50 ký tự' },
              ]}
            >
              <Input
                placeholder="VD: IT, HR, MKT, SALES"
                className="font-mono uppercase"
                onChange={(e) => {
                  form.setFieldsValue({ departmentCode: e.target.value.toUpperCase() });
                }}
              />
            </Form.Item>

            <Form.Item
              name="departmentName"
              label={<span className="text-xs font-semibold text-slate-700">Tên phòng ban</span>}
              rules={[
                { required: true, message: 'Vui lòng nhập tên phòng ban' },
                { max: 255, message: 'Tối đa 255 ký tự' },
              ]}
            >
              <Input placeholder="VD: Phòng Công Nghệ Thông Tin" />
            </Form.Item>
          </div>

          <Form.Item
            name="description"
            label={<span className="text-xs font-semibold text-slate-700">Mô tả chức năng & nhiệm vụ</span>}
          >
            <Input.TextArea
              rows={3}
              placeholder="Mô tả chức năng, nhiệm vụ hoạt động của phòng ban..."
              maxLength={500}
              showCount
            />
          </Form.Item>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            {editingDept && canApproveStructure && (
              <Form.Item
                name="managerId"
                label={<span className="text-xs font-semibold text-slate-700">Trưởng phòng ban</span>}
              >
                <Select
                  placeholder={modalCandidates.length > 0 ? 'Chọn nhân sự thuộc phòng ban' : 'Phòng chưa có nhân sự đủ điều kiện'}
                  disabled={modalCandidates.length === 0}
                  showSearch
                  optionFilterProp="label"
                  options={modalCandidates.map((u) => ({
                    label: `${u.fullName} (${getRoleLabel(u.role)})`,
                    value: u.id,
                  }))}
                />
              </Form.Item>
            )}

            <Form.Item
              name="status"
              label={<span className="text-xs font-semibold text-slate-700">Trạng thái hoạt động</span>}
              rules={[{ required: true, message: 'Vui lòng chọn trạng thái' }]}
            >
              <Select
                options={ACCOUNT_STATUS_OPTIONS}
              />
            </Form.Item>
          </div>

          <div className="flex justify-end gap-2 pt-3 border-t border-slate-100">
            <button
              type="button"
              onClick={() => setModalOpen(false)}
              className="px-4 py-2 border border-slate-200 text-slate-600 rounded-lg text-xs font-medium hover:bg-slate-50 transition"
            >
              Hủy bỏ
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg text-xs font-semibold shadow-xs transition"
            >
              {submitting ? 'Đang lưu...' : editingDept ? 'Cập nhật' : 'Tạo mới'}
            </button>
          </div>
        </Form>
      </Modal>

      {/* Modal Bổ nhiệm nhanh Trưởng phòng ban */}
      <Modal
        title={
          <div className="font-bold text-slate-800 text-base flex items-center gap-2">
            <UserCheck className="text-indigo-600" size={18} />
            <span>Bổ Nhiệm Trưởng Phòng Ban</span>
          </div>
        }
        open={assignModalOpen}
        onCancel={() => setAssignModalOpen(false)}
        footer={null}
        destroyOnHidden
        width={480}
      >
        <div className="mt-3 space-y-4">
          <div className="bg-slate-50 p-3 rounded-xl border border-slate-200 text-xs space-y-1">
            <div className="flex items-center justify-between">
              <span className="text-slate-500">Phòng ban:</span>
              <span className="font-bold text-slate-800">
                {selectedDeptForAssign?.departmentName}
              </span>
            </div>
            <div className="flex items-center justify-between">
              <span className="text-slate-500">Đơn vị:</span>
              <span className="font-medium text-slate-700">
                {selectedDeptForAssign?.branchName}
              </span>
            </div>
            <div className="flex items-center justify-between">
              <span className="text-slate-500">Trưởng phòng hiện tại:</span>
              <span className="font-medium text-indigo-700">
                {selectedDeptForAssign?.managerName || 'Chưa bổ nhiệm'}
              </span>
            </div>
          </div>

          <div>
            <label
              htmlFor="assign-manager-select"
              className="block text-xs font-semibold text-slate-700 mb-1.5"
            >
              Chọn nhân sự trực thuộc phòng ban:
            </label>
            {assignCandidates.length === 0 ? (
              <div className="rounded-lg bg-amber-50/80 px-3 py-2.5 text-xs text-amber-800">
                Phòng ban hiện chưa có nhân sự đủ điều kiện bổ nhiệm (cần nhân sự đang hoạt động trực thuộc phòng ban này, không phải thực tập sinh). Vui lòng tiếp nhận nhân sự vào phòng trước.
              </div>
            ) : (
              <>
                <Select
                  id="assign-manager-select"
                  className="w-full"
                  placeholder="Tìm kiếm và chọn nhân sự trong phòng..."
                  value={assignUserId}
                  onChange={setAssignUserId}
                  showSearch
                  optionFilterProp="label"
                  options={assignCandidates.map((u) => ({
                    label: `${u.fullName} (${getRoleLabel(u.role)})`,
                    value: u.id,
                  }))}
                />
                <p className="text-[11px] text-slate-500 mt-1.5">
                  Chỉ hiển thị nhân sự đang hoạt động trực thuộc phòng ban này và chưa phụ trách phòng ban khác.
                </p>
                {selectedAssignCandidate && ['ROLE_EMPLOYEE', 'ROLE_STAFF'].includes(String(selectedAssignCandidate.role || '').toUpperCase())
                  && String(selectedDeptForAssign?.domain || '').toUpperCase() !== 'GENERAL' && (
                  <p className="mt-1.5 rounded-md bg-indigo-50/70 px-2.5 py-1.5 text-[11px] text-indigo-700">
                    Khi xác nhận, vai trò của nhân sự sẽ được tự động nâng lên <strong>Trưởng phòng</strong> kèm quyền quản lý phòng ban.
                  </p>
                )}
              </>
            )}
          </div>

          <div className="flex items-center justify-between gap-2 pt-3 border-t border-slate-100">
            <div>
              {selectedDeptForAssign?.managerId && (
                <Popconfirm
                  title="Miễn nhiệm trưởng phòng hiện tại?"
                  description={`Gỡ chức danh trưởng phòng của ${selectedDeptForAssign.managerName} khỏi ${selectedDeptForAssign.departmentName}?`}
                  okText="Miễn nhiệm"
                  cancelText="Hủy"
                  okButtonProps={{ danger: true }}
                  onConfirm={handleUnassignManager}
                >
                  <button
                    type="button"
                    disabled={submittingAssign}
                    className="px-3 py-2 text-rose-600 hover:bg-rose-50 rounded-lg text-xs font-medium transition disabled:opacity-50"
                  >
                    Miễn nhiệm
                  </button>
                </Popconfirm>
              )}
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setAssignModalOpen(false)}
                className="px-4 py-2 border border-slate-200 text-slate-600 rounded-lg text-xs font-medium hover:bg-slate-50 transition"
              >
                Hủy
              </button>
              <button
                type="button"
                onClick={handleAssignManager}
                disabled={submittingAssign || !assignUserId || assignCandidates.length === 0}
                className="px-4 py-2 bg-indigo-600 hover:bg-indigo-700 disabled:opacity-50 text-white rounded-lg text-xs font-semibold shadow-xs transition"
              >
                {submittingAssign ? 'Đang bổ nhiệm...' : 'Xác nhận bổ nhiệm'}
              </button>
            </div>
          </div>
        </div>
      </Modal>

      {/* Modal Xem danh sách nhân viên trực thuộc phòng ban */}
      <Modal
        title={
          <div className="font-bold text-slate-800 text-base flex items-center gap-2">
            <Users className="text-indigo-600" size={18} />
            <span>
              Danh Sách Nhân Sự — {selectedDeptForMembers?.departmentName}
            </span>
          </div>
        }
        open={membersModalOpen}
        onCancel={() => setMembersModalOpen(false)}
        footer={[
          <button
            key="close"
            type="button"
            onClick={() => setMembersModalOpen(false)}
            className="px-4 py-1.5 border border-slate-200 text-slate-600 rounded-lg text-xs font-medium hover:bg-slate-50 transition"
          >
            Đóng
          </button>,
        ]}
        destroyOnHidden
        width={700}
      >
        <div className="mt-3">
          {loadingMembers ? (
            <div className="py-8 text-center text-slate-400 text-xs">
              Đang tải danh sách thành viên...
            </div>
          ) : membersList.length === 0 ? (
            <div className="py-8 text-center text-slate-400 text-xs">
              Chưa có nhân sự nào được phân bổ vào phòng ban này.
            </div>
          ) : (
            <div className="overflow-x-auto max-h-96 w-full max-w-full">
              <table className="w-full min-w-[450px] text-left text-xs">
                <thead>
                  <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[10px] font-semibold">
                    <th className="py-2.5 px-3">Nhân sự</th>
                    <th className="py-2.5 px-3 text-center">Trạng thái</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {membersList.map((m) => (
                    <tr key={m.id} className="hover:bg-slate-50/60 transition">
                      <td className="py-2.5 px-3">
                        <div className="font-medium text-slate-900">{m.fullName}</div>
                        <div className="text-[10px] text-slate-400">{m.email}</div>
                      </td>
                      <td className="py-2.5 px-3 text-center">
                        <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-medium ${
                          m.status === 'ACTIVE' ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'
                        }`}>
                          {getAccountStatusLabel(m.status)}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </Modal>
    </div>
  );
};

export default ManageDepartments;
