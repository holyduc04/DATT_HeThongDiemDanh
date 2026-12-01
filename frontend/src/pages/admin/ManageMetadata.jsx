import React, { useState, useEffect } from 'react';
import {
  Sliders,
  Briefcase,
  CalendarDays,
  FileCheck2,
  Plus,
  Edit3,
  Trash2,
  Search,
  Save,
  RotateCcw,
  Cpu,
  Clock,
  Banknote,
  MapPin,
  Settings,
  RefreshCw,
  Shield,
} from 'lucide-react';
import {
  getRoleLabel,
  getAccountStatusLabel,
  getMetadataGroupLabel,
  ROLE_OPTIONS,
  ACCOUNT_STATUS_OPTIONS,
  METADATA_GROUP_OPTIONS,
} from '../../utils/displayLabels';
import {
  Card,
  Tabs,
  Table,
  Button,
  Input,
  InputNumber,
  Select,
  Switch,
  Modal,
  Form,
  Tag,
  Space,
  Popconfirm,
  App as AntdApp,
  Badge,
  Row,
  Col,
  Checkbox,
  Spin,
  Tooltip,
} from 'antd';
import metadataApi from '../../api/metadataApi';
import rbacApi from '../../api/rbacApi';
import { useAuth } from '../../context/AuthContext';

const PERMISSION_MODULE_LABELS = {
  USER: 'Quản lý Nhân sự & Hồ sơ',
  BRANCH: 'Chi nhánh & Địa điểm',
  DEPARTMENT: 'Cơ cấu Phòng ban',
  ORG: 'Cơ cấu Tổ chức',
  ORGANIZATION: 'Cơ cấu Tổ chức',
  SHIFT: 'Danh mục Ca làm việc',
  SCHEDULE: 'Phân ca & Lịch trực',
  ATTENDANCE: 'Chấm công & Điểm danh',
  TIMESHEET: 'Bảng công kỳ',
  CORRECTION: 'Giải trình công',
  LEAVE: 'Quản lý Đơn từ & Nghỉ phép',
  HOLIDAY: 'Ngày nghỉ lễ',
  PAYROLL: 'Bảng lương & Chế độ đãi ngộ',
  COMPENSATION: 'Lương & Chế độ',
  SALARY: 'Lương & Hợp đồng',
  SALARY_ADVANCE: 'Tạm ứng lương',
  DISBURSEMENT: 'Lệnh chi lương',
  INSURANCE: 'Bảo hiểm xã hội',
  POLICY: 'Chính sách & Quy chế',
  REPORT: 'Báo cáo & Tổng quan',
  AUDIT: 'Nhật ký kiểm toán',
  FACE: 'Nhận diện khuôn mặt',
  ROLE: 'Phân quyền & Vai trò',
  RBAC: 'Phân quyền & Vai trò',
  SYSTEM: 'Hệ thống & Cấu hình',
};

export const ManageMetadata = () => {
  const { message } = AntdApp.useApp();
  const { hasPermission } = useAuth();
  const canConfig = hasPermission('system:config');
  const canManageHolidays = hasPermission('holiday:manage');
  const canManageLeavePolicy = hasPermission('leave:policy_manage');
  const availableTabs = [
    ...(canConfig ? ['system_config', 'job_titles'] : []),
    ...(canManageHolidays ? ['public_holidays'] : []),
    ...(canManageLeavePolicy ? ['leave_types'] : []),
  ];
  const [activeTab, setActiveTab] = useState('system_config');
  const [loading, setLoading] = useState(false);
  const [dbRoleOptions, setDbRoleOptions] = useState([]);

  useEffect(() => {
    if (!canConfig) return;
    rbacApi.getRoles()
      .then((roles) => {
        if (Array.isArray(roles) && roles.length > 0) {
          setDbRoleOptions(roles.map((r) => ({
            value: r.roleCode,
            label: r.roleName || getRoleLabel(r.roleCode),
          })));
        }
      })
      .catch(() => {});
  }, [canConfig]);

  // ==========================================
  // TAB 1: SYSTEM CONFIG METADATA
  // ==========================================
  const [metadataList, setMetadataList] = useState([]);
  const [selectedGroup, setSelectedGroup] = useState('ALL');
  const [searchConfig, setSearchConfig] = useState('');
  const [editingValues, setEditingValues] = useState({});
  const [savingKeys, setSavingKeys] = useState({});

  const loadMetadata = async () => {
    setLoading(true);
    try {
      const data = await metadataApi.getAllMetadata();
      setMetadataList(data || []);
      const initialValues = {};
      (data || []).forEach((item) => {
        initialValues[item.configKey] = item.configValue;
      });
      setEditingValues(initialValues);
    } catch (err) {
      message.error('Lỗi khi tải tham số hệ thống: ' + (err.message || 'Không thể kết nối'));
    } finally {
      setLoading(false);
    }
  };

  const handleValueChange = (key, value) => {
    setEditingValues((prev) => ({ ...prev, [key]: value }));
  };

  const handleSaveSingleConfig = async (item) => {
    const val = editingValues[item.configKey];
    if (val === undefined || val === null || String(val).trim() === '') {
      message.warning('Giá trị tham số không được để trống');
      return;
    }
    setSavingKeys((prev) => ({ ...prev, [item.configKey]: true }));
    try {
      await metadataApi.updateMetadata(item.configKey, String(val));
      message.success(`Đã cập nhật tham số "${item.configName}"`);
      loadMetadata();
    } catch (err) {
      message.error('Lỗi cập nhật tham số: ' + (err.response?.data?.message || err.message));
    } finally {
      setSavingKeys((prev) => ({ ...prev, [item.configKey]: false }));
    }
  };

  // ==========================================
  // TAB 2: JOB TITLES
  // ==========================================
  const [jobTitles, setJobTitles] = useState([]);
  const [loadingJobs, setLoadingJobs] = useState(false);
  const [jobModalVisible, setJobModalVisible] = useState(false);
  const [editingJob, setEditingJob] = useState(null);
  const [jobForm] = Form.useForm();
  const [jobSubmitting, setJobSubmitting] = useState(false);

  const loadJobTitles = async () => {
    setLoadingJobs(true);
    try {
      const data = await metadataApi.getAllJobTitles();
      setJobTitles(data || []);
    } catch (err) {
      message.error('Lỗi khi tải danh mục chức danh: ' + (err.message || ''));
    } finally {
      setLoadingJobs(false);
    }
  };

  const openCreateJobModal = () => {
    setEditingJob(null);
    jobForm.resetFields();
    jobForm.setFieldsValue({ level: 1, defaultRole: 'ROLE_EMPLOYEE', status: 'ACTIVE' });
    setJobModalVisible(true);
  };

  const openEditJobModal = (record) => {
    setEditingJob(record);
    jobForm.setFieldsValue({
      titleCode: record.titleCode,
      titleName: record.titleName,
      level: record.level,
      defaultRole: record.defaultRole || 'ROLE_EMPLOYEE',
      description: record.description,
      status: record.status,
    });
    setJobModalVisible(true);
  };

  const handleSaveJob = async () => {
    try {
      const values = await jobForm.validateFields();
      setJobSubmitting(true);
      if (editingJob) {
        await metadataApi.updateJobTitle(editingJob.id, values);
        message.success('Cập nhật chức danh thành công');
      } else {
        await metadataApi.createJobTitle(values);
        message.success('Tạo mới chức danh thành công');
      }
      setJobModalVisible(false);
      loadJobTitles();
    } catch (err) {
      if (err.errorFields) return;
      message.error('Thao tác thất bại: ' + (err.response?.data?.message || err.message));
    } finally {
      setJobSubmitting(false);
    }
  };

  const handleDeleteJob = async (id) => {
    try {
      await metadataApi.deleteJobTitle(id);
      message.success('Đã xóa chức danh thành công');
      loadJobTitles();
    } catch (err) {
      message.error('Xóa chức danh thất bại: ' + (err.response?.data?.message || err.message));
    }
  };

  // ==========================================
  // JOB TITLE PERMISSIONS MODAL STATE & LOGIC
  // ==========================================
  const [permissionModalVisible, setPermissionModalVisible] = useState(false);
  const [selectedJobForPerm, setSelectedJobForPerm] = useState(null);
  const [allPermissions, setAllPermissions] = useState([]);
  const [selectedPermCodes, setSelectedPermCodes] = useState([]);
  const [loadingJobPerms, setLoadingJobPerms] = useState(false);
  const [savingPermissions, setSavingPermissions] = useState(false);

  const openJobPermissionModal = async (record) => {
    setSelectedJobForPerm(record);
    setPermissionModalVisible(true);
    setLoadingJobPerms(true);
    try {
      let perms = allPermissions;
      if (!perms || perms.length === 0) {
        const res = await rbacApi.getAllPermissions();
        perms = res || [];
        setAllPermissions(perms);
      }
      const currentPermsRes = await rbacApi.getJobTitlePermissions(record.id);
      setSelectedPermCodes(Array.from(currentPermsRes || []));
    } catch (err) {
      message.error('Lỗi khi tải dữ liệu phân quyền: ' + (err.message || ''));
    } finally {
      setLoadingJobPerms(false);
    }
  };

  const handleTogglePermission = (code) => {
    setSelectedPermCodes((prev) =>
      prev.includes(code) ? prev.filter((c) => c !== code) : [...prev, code]
    );
  };

  const handleToggleModulePermissions = (modulePerms, allChecked) => {
    const moduleCodes = modulePerms.map((p) => p.code);
    if (allChecked) {
      setSelectedPermCodes((prev) => prev.filter((c) => !moduleCodes.includes(c)));
    } else {
      setSelectedPermCodes((prev) => Array.from(new Set([...prev, ...moduleCodes])));
    }
  };

  const handleSelectAllPermissions = () => {
    setSelectedPermCodes(allPermissions.map((p) => p.code));
  };

  const handleDeselectAllPermissions = () => {
    setSelectedPermCodes([]);
  };

  const handleSaveJobPermissions = async () => {
    if (!selectedJobForPerm) return;
    setSavingPermissions(true);
    try {
      await rbacApi.updateJobTitlePermissions(selectedJobForPerm.id, selectedPermCodes);
      message.success(`Đã cập nhật phân quyền cho chức danh "${selectedJobForPerm.titleName}"`);
      setPermissionModalVisible(false);
    } catch (err) {
      message.error('Lỗi cập nhật quyền: ' + (err.response?.data?.message || err.message));
    } finally {
      setSavingPermissions(false);
    }
  };

  // ==========================================
  // TAB 3: PUBLIC HOLIDAYS
  // ==========================================
  const [holidays, setHolidays] = useState([]);
  const [loadingHolidays, setLoadingHolidays] = useState(false);
  const [holidayModalVisible, setHolidayModalVisible] = useState(false);
  const [editingHoliday, setEditingHoliday] = useState(null);
  const [holidayForm] = Form.useForm();
  const [holidaySubmitting, setHolidaySubmitting] = useState(false);

  const loadHolidays = async () => {
    setLoadingHolidays(true);
    try {
      const data = await metadataApi.getAllHolidays();
      setHolidays(data || []);
    } catch (err) {
      message.error('Lỗi khi tải lịch nghỉ lễ: ' + (err.message || ''));
    } finally {
      setLoadingHolidays(false);
    }
  };

  const openCreateHolidayModal = () => {
    setEditingHoliday(null);
    holidayForm.resetFields();
    holidayForm.setFieldsValue({
      totalDays: 1,
      payMultiplier: 3.0,
      isRecurringYearly: false,
      status: 'ACTIVE',
    });
    setHolidayModalVisible(true);
  };

  const openEditHolidayModal = (record) => {
    setEditingHoliday(record);
    holidayForm.setFieldsValue({
      holidayName: record.holidayName,
      startDate: record.startDate,
      endDate: record.endDate,
      totalDays: record.totalDays,
      payMultiplier: record.payMultiplier,
      isRecurringYearly: record.isRecurringYearly,
      description: record.description,
      status: record.status,
    });
    setHolidayModalVisible(true);
  };

  const handleSaveHoliday = async () => {
    try {
      const values = await holidayForm.validateFields();
      setHolidaySubmitting(true);
      if (editingHoliday) {
        await metadataApi.updateHoliday(editingHoliday.id, values);
        message.success('Cập nhật ngày nghỉ lễ thành công');
      } else {
        await metadataApi.createHoliday(values);
        message.success('Thêm mới ngày nghỉ lễ thành công');
      }
      setHolidayModalVisible(false);
      loadHolidays();
    } catch (err) {
      if (err.errorFields) return;
      message.error('Thao tác thất bại: ' + (err.response?.data?.message || err.message));
    } finally {
      setHolidaySubmitting(false);
    }
  };

  const handleDeleteHoliday = async (id) => {
    try {
      await metadataApi.deleteHoliday(id);
      message.success('Đã xóa ngày lễ thành công');
      loadHolidays();
    } catch (err) {
      message.error('Xóa ngày lễ thất bại: ' + (err.response?.data?.message || err.message));
    }
  };

  // ==========================================
  // TAB 4: LEAVE TYPES
  // ==========================================
  const [leaveTypes, setLeaveTypes] = useState([]);
  const [loadingLeaveTypes, setLoadingLeaveTypes] = useState(false);
  const [leaveModalVisible, setLeaveModalVisible] = useState(false);
  const [editingLeaveType, setEditingLeaveType] = useState(null);
  const [leaveForm] = Form.useForm();
  const [leaveSubmitting, setLeaveSubmitting] = useState(false);

  const loadLeaveTypes = async () => {
    setLoadingLeaveTypes(true);
    try {
      const data = await metadataApi.getAllLeaveTypes();
      setLeaveTypes(data || []);
    } catch (err) {
      message.error('Lỗi khi tải loại nghỉ phép: ' + (err.message || ''));
    } finally {
      setLoadingLeaveTypes(false);
    }
  };

  const openCreateLeaveModal = () => {
    setEditingLeaveType(null);
    leaveForm.resetFields();
    leaveForm.setFieldsValue({
      isPaid: true,
      salaryRate: 100,
      deductAnnualLeave: false,
      requiresAttachment: false,
      approvalTiers: 1,
      status: 'ACTIVE',
    });
    setLeaveModalVisible(true);
  };

  const openEditLeaveModal = (record) => {
    setEditingLeaveType(record);
    leaveForm.setFieldsValue({
      typeCode: record.typeCode,
      typeName: record.typeName,
      isPaid: record.isPaid,
      salaryRate: record.salaryRate,
      deductAnnualLeave: record.deductAnnualLeave,
      requiresAttachment: record.requiresAttachment,
      maxDaysAllowed: record.maxDaysAllowed,
      approvalTiers: record.approvalTiers,
      status: record.status,
    });
    setLeaveModalVisible(true);
  };

  const handleSaveLeaveType = async () => {
    try {
      const values = await leaveForm.validateFields();
      setLeaveSubmitting(true);
      if (editingLeaveType) {
        await metadataApi.updateLeaveType(editingLeaveType.id, values);
        message.success('Cập nhật chính sách nghỉ phép thành công');
      } else {
        await metadataApi.createLeaveType(values);
        message.success('Tạo mới loại nghỉ phép thành công');
      }
      setLeaveModalVisible(false);
      loadLeaveTypes();
    } catch (err) {
      if (err.errorFields) return;
      message.error('Thao tác thất bại: ' + (err.response?.data?.message || err.message));
    } finally {
      setLeaveSubmitting(false);
    }
  };

  const handleDeleteLeaveType = async (id) => {
    try {
      await metadataApi.deleteLeaveType(id);
      message.success('Đã xóa loại nghỉ phép');
      loadLeaveTypes();
    } catch (err) {
      message.error('Xóa loại nghỉ phép thất bại: ' + (err.response?.data?.message || err.message));
    }
  };

  // Load all initial data on mount
  useEffect(() => {
    if (canConfig) {
      loadMetadata();
      loadJobTitles();
    }
    if (canManageHolidays) loadHolidays();
    if (canManageLeavePolicy) loadLeaveTypes();
  }, []);

  // Filtered metadata
  const filteredMetadata = metadataList.filter((item) => {
    const matchGroup = selectedGroup === 'ALL' || item.configGroup === selectedGroup;
    const matchSearch =
      !searchConfig ||
      item.configName?.toLowerCase().includes(searchConfig.toLowerCase()) ||
      item.configKey?.toLowerCase().includes(searchConfig.toLowerCase()) ||
      item.description?.toLowerCase().includes(searchConfig.toLowerCase());
    return matchGroup && matchSearch;
  });

  const METADATA_GROUP_COLORS = {
    AI_BIOMETRICS: { color: 'purple', icon: Cpu },
    ATTENDANCE_RULES: { color: 'blue', icon: Clock },
    PAYROLL_POLICIES: { color: 'green', icon: Banknote },
    GEOFENCE_GPS: { color: 'orange', icon: MapPin },
  };

  const getGroupBadge = (group) => {
    const preset = METADATA_GROUP_COLORS[group];
    if (!preset) {
      return <Tag color="default">{getMetadataGroupLabel(group)}</Tag>;
    }
    const Icon = preset.icon;
    return (
      <Tag color={preset.color} icon={<Icon size={12} className="inline mr-1" />}>
        {getMetadataGroupLabel(group)}
      </Tag>
    );
  };

  const getLevelColor = (level) => {
    const value = Number(level);
    if (Number.isNaN(value)) return 'default';
    if (value >= 9) return 'gold';
    if (value >= 7) return 'purple';
    if (value >= 5) return 'blue';
    if (value >= 3) return 'cyan';
    return 'default';
  };

  // Một nhãn tiếng Việt duy nhất cho trạng thái, logic so sánh theo mã backend.
  const getStatusTag = (status) =>
    status === 'ACTIVE' ? (
      <Tag color="success">{getAccountStatusLabel(status)}</Tag>
    ) : (
      <Tag color="error">{getAccountStatusLabel(status)}</Tag>
    );

  // Table columns for Job Titles
  const jobColumns = [
    {
      title: 'Mã chức danh',
      dataIndex: 'titleCode',
      key: 'titleCode',
      render: (code) => <span className="font-mono font-semibold text-slate-800">{code}</span>,
    },
    {
      title: 'Tên chức danh / Vị trí',
      dataIndex: 'titleName',
      key: 'titleName',
      render: (text) => <span className="font-medium text-slate-900">{text}</span>,
    },
    {
      title: 'Cấp bậc (Level)',
      dataIndex: 'level',
      key: 'level',
      align: 'center',
      render: (level) => (
        <Tag color={getLevelColor(level)} className="font-semibold px-2.5 py-0.5">
          Cấp {level}
        </Tag>
      ),
    },
    {
      title: 'Vai trò phân quyền hệ thống',
      dataIndex: 'defaultRole',
      key: 'defaultRole',
      align: 'center',
      render: (role) =>
        <Tag color="blue">{getRoleLabel(role)}</Tag>,
    },
    {
      title: 'Mô tả nhiệm vụ',
      dataIndex: 'description',
      key: 'description',
      render: (desc) => <span className="text-slate-600 text-xs">{desc || '—'}</span>,
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      align: 'center',
      render: (st) => getStatusTag(st),
    },
    {
      title: 'Hành động',
      key: 'actions',
      align: 'center',
      render: (_, record) => (
        <Space direction="horizontal" size="small">
          <Tooltip title="Cấu hình quyền chức danh">
            <Button
              type="text"
              aria-label={`Phân quyền chức danh ${record.titleName || ''}`}
              icon={<Shield size={15} className="text-emerald-600" />}
              onClick={() => openJobPermissionModal(record)}
            />
          </Tooltip>
          <Button
            type="text"
            aria-label={`Sửa chức danh ${record.titleName || ''}`}
            icon={<Edit3 size={15} className="text-indigo-600" />}
            onClick={() => openEditJobModal(record)}
          />
          <Popconfirm
            title="Xác nhận xóa chức danh?"
            description="Bạn có chắc muốn xóa chức danh này khỏi hệ thống?"
            onConfirm={() => handleDeleteJob(record.id)}
            okText="Xóa"
            cancelText="Hủy"
            okButtonProps={{ danger: true }}
          >
            <Button type="text" aria-label={`Xóa chức danh ${record.titleName || ''}`} icon={<Trash2 size={15} className="text-rose-500" />} />
          </Popconfirm>
        </Space>
      ),
    },
  ];

  // Table columns for Holidays
  const holidayColumns = [
    {
      title: 'Tên ngày Lễ / Tết',
      dataIndex: 'holidayName',
      key: 'holidayName',
      render: (text) => <span className="font-semibold text-slate-900">{text}</span>,
    },
    {
      title: 'Khoảng thời gian',
      key: 'dateRange',
      render: (_, record) => (
        <span className="text-slate-700 text-xs font-mono">
          {record.startDate} &rarr; {record.endDate}
        </span>
      ),
    },
    {
      title: 'Số ngày nghỉ',
      dataIndex: 'totalDays',
      key: 'totalDays',
      align: 'center',
      render: (days) => <Tag color="blue">{days} ngày</Tag>,
    },
    {
      title: 'Hệ số lương OT',
      dataIndex: 'payMultiplier',
      key: 'payMultiplier',
      align: 'center',
      render: (mult) => <Tag color="magenta">x{Number(mult).toFixed(1)} ({Math.round(Number(mult) * 100)}%)</Tag>,
    },
    {
      title: 'Lặp hàng năm',
      dataIndex: 'isRecurringYearly',
      key: 'isRecurringYearly',
      align: 'center',
      render: (rec) =>
        rec ? <Tag color="green">Có</Tag> : <Tag color="default">Không</Tag>,
    },
    {
      title: 'Ghi chú',
      dataIndex: 'description',
      key: 'description',
      render: (desc) => <span className="text-slate-500 text-xs">{desc || '—'}</span>,
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      align: 'center',
      render: (st) => getStatusTag(st),
    },
    {
      title: 'Hành động',
      key: 'actions',
      align: 'center',
      render: (_, record) => (
        <Space size="small">
          <Button
            type="text"
            aria-label={`Sửa ngày nghỉ lễ ${record.holidayName || ''}`}
            icon={<Edit3 size={15} className="text-indigo-600" />}
            onClick={() => openEditHolidayModal(record)}
          />
          <Popconfirm
            title="Xác nhận xóa ngày lễ?"
            onConfirm={() => handleDeleteHoliday(record.id)}
            okText="Xóa"
            cancelText="Hủy"
            okButtonProps={{ danger: true }}
          >
            <Button type="text" aria-label={`Xóa ngày nghỉ lễ ${record.holidayName || ''}`} icon={<Trash2 size={15} className="text-rose-500" />} />
          </Popconfirm>
        </Space>
      ),
    },
  ];

  // Table columns for Leave Types
  const leaveColumns = [
    {
      title: 'Mã loại phép',
      dataIndex: 'typeCode',
      key: 'typeCode',
      render: (code) => <span className="font-mono font-semibold text-slate-800">{code}</span>,
    },
    {
      title: 'Tên chế độ nghỉ phép',
      dataIndex: 'typeName',
      key: 'typeName',
      render: (text) => <span className="font-medium text-slate-900">{text}</span>,
    },
    {
      title: 'Hưởng lương',
      dataIndex: 'salaryRate',
      key: 'salaryRate',
      align: 'center',
      render: (rate, record) =>
        record.isPaid ? (
          <Tag color="cyan">{Number(rate).toFixed(0)}% Lương</Tag>
        ) : (
          <Tag color="volcano">Không lương</Tag>
        ),
    },
    {
      title: 'Trừ phép năm',
      dataIndex: 'deductAnnualLeave',
      key: 'deductAnnualLeave',
      align: 'center',
      render: (deduct) =>
        deduct ? <Tag color="orange">Có trừ quỹ</Tag> : <Tag color="default">Không trừ</Tag>,
    },
    {
      title: 'Cần minh chứng',
      dataIndex: 'requiresAttachment',
      key: 'requiresAttachment',
      align: 'center',
      render: (att) =>
        att ? <Tag color="purple">Bắt buộc</Tag> : <Tag color="default">Tùy chọn</Tag>,
    },
    {
      title: 'Số cấp duyệt',
      dataIndex: 'approvalTiers',
      key: 'approvalTiers',
      align: 'center',
      render: (tiers) => (
        <Badge
          count={`${tiers} cấp`}
          style={{ backgroundColor: tiers === 2 ? '#f59e0b' : '#10b981' }}
        />
      ),
    },
    {
      title: 'Trạng thái',
      dataIndex: 'status',
      key: 'status',
      align: 'center',
      render: (st) => getStatusTag(st),
    },
    {
      title: 'Hành động',
      key: 'actions',
      align: 'center',
      render: (_, record) => (
        <Space size="small">
          <Button
            type="text"
            aria-label={`Sửa chính sách ${record.typeName || ''}`}
            icon={<Edit3 size={15} className="text-indigo-600" />}
            onClick={() => openEditLeaveModal(record)}
          />
          <Popconfirm
            title="Xác nhận xóa loại phép?"
            onConfirm={() => handleDeleteLeaveType(record.id)}
            okText="Xóa"
            cancelText="Hủy"
            okButtonProps={{ danger: true }}
          >
            <Button type="text" aria-label={`Xóa chính sách ${record.typeName || ''}`} icon={<Trash2 size={15} className="text-rose-500" />} />
          </Popconfirm>
        </Space>
      ),
    },
  ];

  return (
    <div className="p-6 max-w-7xl mx-auto space-y-6">
      {/* Header */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 bg-white p-6 rounded-2xl shadow-sm border border-slate-200">
        <div>
          <div className="flex items-center gap-2">
            <span className="p-2 rounded-xl bg-indigo-50 text-indigo-600">
              <Settings size={22} />
            </span>
            <h1 className="text-2xl font-bold text-slate-900 tracking-tight">
              Danh Mục Quản Trị & Cấu Hình Hệ Thống
            </h1>
          </div>
          <p className="text-sm text-slate-500 mt-1">
            Quản trị tập trung toàn bộ tham số vận hành, danh mục chức danh, lịch nghỉ lễ và quy chế đơn từ.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            icon={<RotateCcw size={15} />}
            onClick={() => {
              if (canConfig) { loadMetadata(); loadJobTitles(); }
              if (canManageHolidays) loadHolidays();
              if (canManageLeavePolicy) loadLeaveTypes();
            }}
          >
            Làm mới
          </Button>
        </div>
      </div>

      {/* Main Tabs */}
      <Card className="shadow-sm rounded-2xl border-slate-200" styles={{ body: { padding: '20px' } }}>
        <Tabs
          activeKey={availableTabs.includes(activeTab) ? activeTab : availableTabs[0]}
          onChange={setActiveTab}
          type="card"
          size="middle"
          items={[
            {
              key: 'system_config',
              label: (
                <span className="flex items-center gap-2 px-1">
                  <Sliders size={16} />
                  <span>Tham số cấu hình hệ thống</span>
                  <Badge count={metadataList.length} overflowCount={99} style={{ backgroundColor: '#6366f1' }} />
                </span>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  {/* Filters bar */}
                  <div className="flex flex-col md:flex-row gap-3 items-center justify-between bg-slate-50 p-4 rounded-xl border border-slate-200">
<div className="flex flex-wrap items-center gap-2 w-full md:w-auto">
                        <span className="text-xs font-semibold text-slate-600 uppercase tracking-wider">
                          Phân hệ:
                        </span>
                        <Select
                          value={selectedGroup}
                          onChange={setSelectedGroup}
                          className="w-56"
                          aria-label="Lọc tham số theo phân hệ"
                          options={[
                            { value: 'ALL', label: `Tất cả phân hệ (${metadataList.length})` },
                            ...METADATA_GROUP_OPTIONS,
                          ]}
                        />
                      </div>
                      <div className="w-full md:w-72">
                        <Input
                          placeholder="Tìm kiếm tham số, mã key hoặc mô tả..."
                          prefix={<Search size={15} className="text-slate-400" />}
                          value={searchConfig}
                          onChange={(e) => setSearchConfig(e.target.value)}
                          aria-label="Tìm kiếm tham số cấu hình"
                          allowClear
                        />
                      </div>
                  </div>

                  {/* Metadata items list */}
                  <div className="grid grid-cols-1 gap-3">
                    {filteredMetadata.map((item) => {
                      const isSaving = savingKeys[item.configKey] || false;
                      const hasChanged = editingValues[item.configKey] !== item.configValue;

                      return (
                        <div
                          key={item.configKey}
                          className="flex flex-col lg:flex-row lg:items-center justify-between p-4 bg-white border border-slate-200 rounded-xl hover:border-indigo-300 transition-all gap-4"
                        >
                          <div className="space-y-1 flex-1">
                            <div className="flex items-center gap-2 flex-wrap">
                              {getGroupBadge(item.configGroup)}
                              <span className="font-semibold text-slate-900 text-sm">
                                {item.configName}
                              </span>
                              <span className="font-mono text-xs bg-slate-100 text-slate-600 px-2 py-0.5 rounded border border-slate-200">
                                {item.configKey}
                              </span>
                              {item.isSystem && (
                                <Tag color="geekblue" className="text-[10px]">Lõi hệ thống</Tag>
                              )}
                            </div>
                            <p className="text-xs text-slate-500 leading-relaxed max-w-3xl">
                              {item.description}
                            </p>
                          </div>

                          <div className="flex items-center gap-3">
                            {item.dataType === 'BOOLEAN' ? (
                              <Switch
                                checked={editingValues[item.configKey] === 'true'}
                                onChange={(checked) =>
                                  handleValueChange(item.configKey, checked ? 'true' : 'false')
                                }
                                checkedChildren="BẬT"
                                unCheckedChildren="TẮT"
                              />
                            ) : item.dataType === 'NUMBER' ? (
                              <InputNumber
                                value={
                                  editingValues[item.configKey] === '' ||
                                  editingValues[item.configKey] == null
                                    ? null
                                    : Number(editingValues[item.configKey])
                                }
                                onChange={(val) =>
                                  handleValueChange(
                                    item.configKey,
                                    val === null || val === undefined ? '' : String(val)
                                  )
                                }
                                className="w-36"
                              />
                            ) : (
                              <Input
                                value={editingValues[item.configKey] ?? ''}
                                onChange={(e) => handleValueChange(item.configKey, e.target.value)}
                                className="w-48 lg:w-64"
                              />
                            )}

                            <Button
                              type={hasChanged ? 'primary' : 'default'}
                              icon={<Save size={14} />}
                              loading={isSaving}
                              disabled={!hasChanged}
                              onClick={() => handleSaveSingleConfig(item)}
                            >
                              Lưu
                            </Button>
                          </div>
                        </div>
                      );
                    })}

                    {filteredMetadata.length === 0 ? (
                      <div className="text-center py-12 text-slate-400">
                        <RefreshCw size={18} className={`mx-auto mb-2 ${loading ? 'animate-spin' : 'hidden'}`} />
                        {loading
                          ? 'Đang tải tham số cấu hình...'
                          : 'Không tìm thấy tham số cấu hình phù hợp với bộ lọc.'}
                      </div>
                    ) : null}
                  </div>
                </div>
              ),
            },
            {
              key: 'job_titles',
              label: (
                <span className="flex items-center gap-2 px-1">
                  <Briefcase size={16} />
                  <span>Chức danh & Vị trí công việc</span>
                  <Badge count={jobTitles.length} style={{ backgroundColor: '#8b5cf6' }} />
                </span>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  <div className="flex justify-between items-center bg-slate-50 p-4 rounded-xl border border-slate-200">
                    <div>
                      <h3 className="font-semibold text-slate-800 text-sm">Danh mục Chức danh Doanh nghiệp</h3>
                      <p className="text-xs text-slate-500">Phân cấp bậc chức vụ từ Ban Giám Đốc đến Thực Tập Sinh</p>
                    </div>
                    <Button
                      type="primary"
                      icon={<Plus size={16} />}
                      className="bg-indigo-600"
                      onClick={openCreateJobModal}
                    >
                      Thêm chức danh
                    </Button>
                  </div>
                  <Table
                    columns={jobColumns}
                    dataSource={jobTitles}
                    rowKey="id"
                    loading={loadingJobs}
                    scroll={{ x: 'max-content' }}
                    locale={{ emptyText: 'Chưa có chức danh nào. Bấm "Thêm chức danh" để tạo mới.' }}
                    pagination={{ pageSize: 10 }}
                    size="middle"
                  />
                </div>
              ),
            },
            {
              key: 'public_holidays',
              label: (
                <span className="flex items-center gap-2 px-1">
                  <CalendarDays size={16} />
                  <span>Lịch nghỉ Lễ / Tết</span>
                  <Badge count={holidays.length} style={{ backgroundColor: '#ec4899' }} />
                </span>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  <div className="flex justify-between items-center bg-slate-50 p-4 rounded-xl border border-slate-200">
                    <div>
                      <h3 className="font-semibold text-slate-800 text-sm">Lịch Ngày Nghỉ Lễ / Tết Toàn Quốc</h3>
                      <p className="text-xs text-slate-500">Căn cứ tự động miễn trừ chấm công & tính hệ số lương OT Lễ x300%</p>
                    </div>
                    <Button
                      type="primary"
                      icon={<Plus size={16} />}
                      className="bg-indigo-600"
                      onClick={openCreateHolidayModal}
                    >
                      Thêm ngày nghỉ lễ
                    </Button>
                  </div>
                  <Table
                    columns={holidayColumns}
                    dataSource={holidays}
                    rowKey="id"
                    loading={loadingHolidays}
                    scroll={{ x: 'max-content' }}
                    locale={{ emptyText: 'Chưa có ngày nghỉ lễ nào được khai báo.' }}
                    pagination={{ pageSize: 10 }}
                    size="middle"
                  />
                </div>
              ),
            },
            {
              key: 'leave_types',
              label: (
                <span className="flex items-center gap-2 px-1">
                  <FileCheck2 size={16} />
                  <span>Chính sách loại nghỉ phép</span>
                  <Badge count={leaveTypes.length} style={{ backgroundColor: '#10b981' }} />
                </span>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  <div className="flex justify-between items-center bg-slate-50 p-4 rounded-xl border border-slate-200">
                    <div>
                      <h3 className="font-semibold text-slate-800 text-sm">Chính Sách & Chế Độ Nghỉ Phép</h3>
                      <p className="text-xs text-slate-500">Quy định tỷ lệ hưởng lương, trừ phép năm và phân cấp phê duyệt 1 hoặc 2 cấp</p>
                    </div>
                    <Button
                      type="primary"
                      icon={<Plus size={16} />}
                      className="bg-indigo-600"
                      onClick={openCreateLeaveModal}
                    >
                      Thêm loại nghỉ phép
                    </Button>
                  </div>
                  <Table
                    columns={leaveColumns}
                    dataSource={leaveTypes}
                    rowKey="id"
                    loading={loadingLeaveTypes}
                    scroll={{ x: 'max-content' }}
                    locale={{ emptyText: 'Chưa có chính sách nghỉ phép nào. Bấm "Thêm loại nghỉ phép" để tạo mới.' }}
                    pagination={{ pageSize: 10 }}
                    size="middle"
                  />
                </div>
              ),
            },
          ].filter((item) => availableTabs.includes(item.key))}
        />
      </Card>

      {/* MODAL: CHỨC DANH */}
      <Modal
        title={editingJob ? 'Chỉnh sửa Chức danh / Vị trí' : 'Thêm mới Chức danh / Vị trí'}
        open={jobModalVisible}
        onOk={handleSaveJob}
        onCancel={() => setJobModalVisible(false)}
        confirmLoading={jobSubmitting}
        okText="Lưu thông tin"
        cancelText="Hủy"
        destroyOnHidden
      >
        <Form form={jobForm} layout="vertical" className="mt-4">
          <Form.Item
            name="titleCode"
            label="Mã chức danh"
            rules={[{ required: true, message: 'Vui lòng nhập mã chức danh (ví dụ: TECH_LEAD)' }]}
          >
            <Input placeholder="ví dụ: DEPT_HEAD, STAFF, DEV_LEAD" className="font-mono uppercase" />
          </Form.Item>
          <Form.Item
            name="titleName"
            label="Tên gọi chức danh / Vị trí"
            rules={[{ required: true, message: 'Vui lòng nhập tên gọi chức danh' }]}
          >
            <Input placeholder="ví dụ: Trưởng Phòng Chuyên Môn, Kỹ Sư Phần Mềm" />
          </Form.Item>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="level"
                label="Cấp bậc phân quyền (1 - 10)"
                rules={[{ required: true, message: 'Chọn cấp bậc' }]}
              >
                <InputNumber min={1} max={10} className="w-full" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                name="defaultRole"
                label="Vai trò hệ thống mặc định"
                rules={[{ required: true, message: 'Chọn vai trò hệ thống mặc định' }]}
                tooltip="Khi nhân viên được gán chức danh này, hệ thống sẽ tự động gán quyền tương ứng"
              >
                <Select
                  options={dbRoleOptions.length > 0 ? dbRoleOptions : ROLE_OPTIONS}
                />
              </Form.Item>
            </Col>
          </Row>
          <Form.Item name="status" label="Trạng thái áp dụng">
            <Select options={ACCOUNT_STATUS_OPTIONS} />
          </Form.Item>
          <Form.Item name="description" label="Mô tả chức năng nhiệm vụ">
            <Input.TextArea rows={3} placeholder="Mô tả trách nhiệm vị trí công việc..." />
          </Form.Item>
        </Form>
      </Modal>

      {/* MODAL: NGÀY NGHỈ LỄ */}
      <Modal
        title={editingHoliday ? 'Chỉnh sửa Ngày nghỉ Lễ / Tết' : 'Thêm mới Ngày nghỉ Lễ / Tết'}
        open={holidayModalVisible}
        onOk={handleSaveHoliday}
        onCancel={() => setHolidayModalVisible(false)}
        confirmLoading={holidaySubmitting}
        okText="Lưu thông tin"
        cancelText="Hủy"
        destroyOnHidden
      >
        <Form form={holidayForm} layout="vertical" className="mt-4">
          <Form.Item
            name="holidayName"
            label="Tên kỳ nghỉ Lễ / Tết"
            rules={[{ required: true, message: 'Vui lòng nhập tên ngày lễ' }]}
          >
            <Input placeholder="ví dụ: Tết Nguyên Đán, Ngày Quốc Khánh 2/9" />
          </Form.Item>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="startDate"
                label="Ngày bắt đầu (YYYY-MM-DD)"
                rules={[{ required: true, message: 'Chọn ngày bắt đầu' }]}
              >
                <Input type="date" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                name="endDate"
                label="Ngày kết thúc (YYYY-MM-DD)"
                rules={[{ required: true, message: 'Chọn ngày kết thúc' }]}
              >
                <Input type="date" />
              </Form.Item>
            </Col>
          </Row>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="totalDays"
                label="Số ngày nghỉ"
                rules={[{ required: true, message: 'Nhập số ngày nghỉ' }]}
              >
                <InputNumber min={1} max={31} className="w-full" addonAfter="ngày" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                name="payMultiplier"
                label="Hệ số lương OT ngày lễ"
                rules={[{ required: true, message: 'Nhập hệ số lương' }]}
              >
                <InputNumber min={1.0} step={0.5} className="w-full" addonAfter="lần" />
              </Form.Item>
            </Col>
          </Row>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item name="status" label="Trạng thái">
                <Select options={ACCOUNT_STATUS_OPTIONS} />
              </Form.Item>
            </Col>
          </Row>
          <Form.Item name="isRecurringYearly" valuePropName="checked" label="Lặp lại định kỳ hàng năm" style={{ marginBottom: 0 }}>
            <Switch aria-label="Lặp lại định kỳ hàng năm" />
          </Form.Item>
          <Form.Item name="description" label="Ghi chú chi tiết">
            <Input.TextArea rows={2} placeholder="Căn cứ quyết định nghỉ lễ..." />
          </Form.Item>
        </Form>
      </Modal>

      {/* MODAL: LOẠI NGHỈ PHÉP */}
      <Modal
        title={editingLeaveType ? 'Chỉnh sửa Loại nghỉ phép' : 'Thêm mới Loại nghỉ phép'}
        open={leaveModalVisible}
        onOk={handleSaveLeaveType}
        onCancel={() => setLeaveModalVisible(false)}
        confirmLoading={leaveSubmitting}
        okText="Lưu chính sách"
        cancelText="Hủy"
        destroyOnHidden
      >
        <Form form={leaveForm} layout="vertical" className="mt-4">
          <Form.Item
            name="typeCode"
            label="Mã loại nghỉ phép"
            rules={[{ required: true, message: 'Nhập mã loại phép (ví dụ: SICK_LEAVE)' }]}
          >
            <Input placeholder="ví dụ: ANNUAL, SICK, MATERNITY" className="font-mono uppercase" />
          </Form.Item>
          <Form.Item
            name="typeName"
            label="Tên gọi chế độ nghỉ phép"
            rules={[{ required: true, message: 'Nhập tên loại nghỉ phép' }]}
          >
            <Input placeholder="ví dụ: Nghỉ phép năm hưởng nguyên lương, Nghỉ ốm đau" />
          </Form.Item>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item name="isPaid" valuePropName="checked" label="Có hưởng lương" style={{ marginBottom: 0 }}>
                <Switch aria-label="Có hưởng lương" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item name="salaryRate" label="Tỷ lệ hưởng lương (%)">
                <InputNumber min={0} max={100} step={5} className="w-full" addonAfter="%" />
              </Form.Item>
            </Col>
          </Row>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item name="deductAnnualLeave" valuePropName="checked" label="Trừ vào quỹ phép năm" style={{ marginBottom: 0 }}>
                <Switch aria-label="Trừ vào quỹ phép năm" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item name="requiresAttachment" valuePropName="checked" label="Yêu cầu đính kèm minh chứng" style={{ marginBottom: 0 }}>
                <Switch aria-label="Yêu cầu đính kèm minh chứng" />
              </Form.Item>
            </Col>
          </Row>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item name="approvalTiers" label="Số cấp phê duyệt bắt buộc">
                <Select
                  options={[
                    { value: 1, label: '1 cấp' },
                    { value: 2, label: '2 cấp' },
                  ]}
                />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item name="status" label="Trạng thái">
                <Select options={ACCOUNT_STATUS_OPTIONS} />
              </Form.Item>
            </Col>
          </Row>
        </Form>
      </Modal>

      {/* MODAL: PHÂN QUYỀN HẠT NHÂN CHO CHỨC DANH */}
      <Modal
        title={
          <div className="flex items-center gap-2 text-base font-semibold text-slate-900 border-b pb-3">
            <Shield className="text-emerald-600" size={20} />
            <span>Phân quyền cho chức danh: {selectedJobForPerm?.titleName}</span>
          </div>
        }
        open={permissionModalVisible}
        onCancel={() => setPermissionModalVisible(false)}
        footer={[
          <Button key="cancel" onClick={() => setPermissionModalVisible(false)}>
            Hủy
          </Button>,
          <Button
            key="save"
            type="primary"
            className="bg-emerald-600 hover:bg-emerald-500"
            loading={savingPermissions}
            onClick={handleSaveJobPermissions}
          >
            Lưu cấu hình quyền ({selectedPermCodes.length})
          </Button>,
        ]}
        width={850}
        destroyOnHidden
      >
        {loadingJobPerms ? (
          <div className="flex flex-col items-center justify-center py-12 gap-3">
            <Spin size="large" />
            <span className="text-sm text-slate-500">Đang tải danh mục quyền...</span>
          </div>
        ) : (
          <div className="space-y-4 max-h-[65vh] overflow-y-auto pr-2">
            {/* Header info */}
            <div className="bg-slate-50 border border-slate-200 rounded-xl p-3 flex flex-wrap items-center justify-between gap-2">
              <div className="text-xs text-slate-600">
                <span className="font-semibold text-slate-800">Cấp bậc:</span> Cấp {selectedJobForPerm?.level} |{' '}
                <span className="font-semibold text-slate-800">Vai trò mặc định:</span>{' '}
                {getRoleLabel(selectedJobForPerm?.defaultRole)}
                <div className="text-slate-500 mt-0.5">
                  Nhân viên giữ chức danh này sẽ tự động kế thừa tất cả các quyền được tích chọn bên dưới.
                </div>
              </div>
              <div className="flex items-center gap-2">
                <Button size="small" onClick={handleSelectAllPermissions}>
                  Chọn tất cả
                </Button>
                <Button size="small" onClick={handleDeselectAllPermissions}>
                  Bỏ chọn tất cả
                </Button>
              </div>
            </div>

            {/* Modules list */}
            {Object.entries(
              allPermissions.reduce((acc, perm) => {
                const mod = perm.module || 'OTHER';
                if (!acc[mod]) acc[mod] = [];
                acc[mod].push(perm);
                return acc;
              }, {})
            ).map(([moduleKey, perms]) => {
              const moduleCheckedCount = perms.filter((p) => selectedPermCodes.includes(p.code)).length;
              const allChecked = moduleCheckedCount === perms.length;
              const indeterminate = moduleCheckedCount > 0 && moduleCheckedCount < perms.length;

              return (
                <div key={moduleKey} className="border border-slate-200 rounded-xl overflow-hidden bg-white shadow-sm">
                  <div className="bg-slate-50 px-4 py-2.5 flex items-center justify-between border-b border-slate-200">
                    <div className="flex items-center gap-2">
                      <Checkbox
                        indeterminate={indeterminate}
                        checked={allChecked}
                        onChange={() => handleToggleModulePermissions(perms, allChecked)}
                      />
                      <span className="font-semibold text-sm text-slate-800">
                        {PERMISSION_MODULE_LABELS[moduleKey] || moduleKey}
                      </span>
                    </div>
                    <Tag color={moduleCheckedCount > 0 ? 'processing' : 'default'} className="rounded-full px-2">
                      {moduleCheckedCount}/{perms.length} quyền
                    </Tag>
                  </div>
                  <div className="p-3 grid grid-cols-1 md:grid-cols-2 gap-2">
                    {perms.map((perm) => {
                      const isChecked = selectedPermCodes.includes(perm.code);
                      return (
                        <label
                          key={perm.code}
                          className={`flex items-start gap-2.5 p-2 rounded-lg border transition-all cursor-pointer select-none ${
                            isChecked
                              ? 'bg-emerald-50/60 border-emerald-300'
                              : 'bg-white border-slate-100 hover:border-slate-300'
                          }`}
                        >
                          <Checkbox
                            checked={isChecked}
                            onChange={() => handleTogglePermission(perm.code)}
                            className="mt-0.5"
                          />
                          <div className="flex-1 min-w-0">
                            <div className="text-xs font-medium text-slate-800 leading-snug">
                              {perm.name}
                            </div>
                            <div className="text-[11px] text-slate-500 leading-snug mt-0.5 line-clamp-2">
                              {perm.description}
                            </div>
                          </div>
                        </label>
                      );
                    })}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </Modal>
    </div>
  );
};

export default ManageMetadata;
