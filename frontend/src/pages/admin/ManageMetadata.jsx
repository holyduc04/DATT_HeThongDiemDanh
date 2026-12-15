import React, { useState, useEffect } from 'react';
import {
  Sliders,
  Briefcase,
  CalendarDays,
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
} from 'lucide-react';
import {
  getAccountStatusLabel,
  getMetadataGroupLabel,
  getOvertimeDayTypeLabel,
  getOvertimeTimeBandLabel,
  ACCOUNT_STATUS_OPTIONS,
  METADATA_GROUP_OPTIONS,
  OVERTIME_DAY_TYPE_OPTIONS,
  OVERTIME_TIME_BAND_OPTIONS,
} from '../../utils/displayLabels';
import {
  Alert,
  Card,
  Checkbox,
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
} from 'antd';
import dayjs from 'dayjs';
import metadataApi from '../../api/metadataApi';
import systemConfigApi from '../../api/systemConfigApi';
import { leaveApi } from '../../api/leaveApi';
import { policyApi } from '../../api/policyApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import rbacApi from '../../api/rbacApi';
import { useAuth } from '../../context/AuthContext';

export const ManageMetadata = () => {
  const { message } = AntdApp.useApp();
  const { hasPermission } = useAuth();
  const canConfig = hasPermission('system:config');
  const canManageHolidays = hasPermission('holiday:manage');
  const canAssignSchedule = hasPermission('schedule:assign');
  const canManageOvertimePolicies = canConfig || hasPermission('leave:policy_manage');
  const canReadPolicies = hasPermission('policy:read');
  const availableTabs = [
    ...(canConfig ? ['system_config', 'job_titles'] : []),
    ...(canManageHolidays || canAssignSchedule ? ['public_holidays'] : []),
    ...(canManageOvertimePolicies ? ['overtime_policies'] : []),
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
  const [activePolicies, setActivePolicies] = useState([]);
  const [confirmingConfig, setConfirmingConfig] = useState(null);
  const [configConfirmForm] = Form.useForm();
  const [configConfirmSubmitting, setConfigConfirmSubmitting] = useState(false);
  const [dynamicConfigs, setDynamicConfigs] = useState([]);
  const [dynamicEditing, setDynamicEditing] = useState({});
  const [savingDynamicKeys, setSavingDynamicKeys] = useState({});

  const loadDynamicConfigs = async () => {
    try {
      const data = await systemConfigApi.getAll();
      const list = Array.isArray(data) ? data : [];
      setDynamicConfigs(list);
      const initMap = {};
      list.forEach((item) => {
        initMap[item.configKey] = item.configValue;
      });
      setDynamicEditing(initMap);
    } catch {
      setDynamicConfigs([]);
    }
  };

  const handleSaveDynamicConfig = async (item, overrideVal) => {
    const val = overrideVal !== undefined ? overrideVal : dynamicEditing[item.configKey];
    if (val === undefined || val === null || String(val).trim() === '') {
      message.warning('Giá trị cấu hình không được để trống');
      return;
    }
    setSavingDynamicKeys((prev) => ({ ...prev, [item.configKey]: true }));
    try {
      await systemConfigApi.update(item.configKey, String(val).trim());
      message.success(`Đã cập nhật cấu hình "${item.configName}" thành công.`);
      await loadDynamicConfigs();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể cập nhật cấu hình động'));
    } finally {
      setSavingDynamicKeys((prev) => ({ ...prev, [item.configKey]: false }));
    }
  };

  const loadMetadata = async () => {
    setLoading(true);
    try {
      const [data] = await Promise.all([
        metadataApi.getAllMetadata(),
        loadDynamicConfigs(),
      ]);
      setMetadataList(data || []);
      const initialValues = {};
      (data || []).forEach((item) => {
        initialValues[item.configKey] = item.configValue;
      });
      setEditingValues(initialValues);
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.system.loadMetadataFailed));
    } finally {
      setLoading(false);
    }
  };

  const loadActivePolicies = async () => {
    if (!canReadPolicies) return;
    try {
      const data = await policyApi.list();
      setActivePolicies(Array.isArray(data) ? data.filter((p) => p.active) : []);
    } catch {
      setActivePolicies([]);
    }
  };

  const handleValueChange = (key, value) => {
    setEditingValues((prev) => ({ ...prev, [key]: value }));
  };

  const handleSaveSingleConfig = (item) => {
    const val = editingValues[item.configKey];
    if (val === undefined || val === null || String(val).trim() === '') {
      message.warning('Giá trị tham số không được để trống');
      return;
    }
    configConfirmForm.resetFields();
    configConfirmForm.setFieldsValue({
      reason: '',
      sourcePolicyId: undefined,
      publishAnnouncement: false,
      acknowledgedResponsibility: false,
    });
    setConfirmingConfig({
      item,
      oldValue: item.configValue,
      newValue: String(val).trim(),
    });
  };

  const handleConfirmSaveConfig = async () => {
    if (!confirmingConfig) return;
    try {
      const values = await configConfirmForm.validateFields();
      const { item, newValue } = confirmingConfig;
      setConfigConfirmSubmitting(true);
      setSavingKeys((prev) => ({ ...prev, [item.configKey]: true }));
      await metadataApi.updateMetadata(item.configKey, newValue, {
        reason: values.reason.trim(),
        sourcePolicyId: values.sourcePolicyId || null,
        publishAnnouncement: Boolean(values.publishAnnouncement),
        acknowledgedResponsibility: true,
      });
      message.success(
        values.publishAnnouncement
          ? `Đã cập nhật tham số "${item.configName}" và tự động đăng Thông báo tới nhân viên.`
          : `Đã cập nhật tham số "${item.configName}" và ghi nhật ký kiểm toán.`
      );
      setConfirmingConfig(null);
      configConfirmForm.resetFields();
      loadMetadata();
    } catch (err) {
      if (err?.errorFields) return;
      message.error(getErrorMessage(err, UI_MESSAGES.system.updateMetadataFailed));
    } finally {
      setConfigConfirmSubmitting(false);
      if (confirmingConfig?.item?.configKey) {
        setSavingKeys((prev) => ({ ...prev, [confirmingConfig.item.configKey]: false }));
      }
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
      const data = await metadataApi.getAllJobTitles(true);
      setJobTitles(data || []);
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.system.loadJobTitlesFailed));
    } finally {
      setLoadingJobs(false);
    }
  };

  const openCreateJobModal = () => {
    setEditingJob(null);
    jobForm.resetFields();
    jobForm.setFieldsValue({ level: 1, status: 'ACTIVE' });
    setJobModalVisible(true);
  };

  const openEditJobModal = (record) => {
    setEditingJob(record);
    jobForm.setFieldsValue({
      titleCode: record.titleCode,
      titleName: record.titleName,
      level: record.level,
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
      message.error(getErrorMessage(err, UI_MESSAGES.system.saveJobTitleFailed));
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
      message.error(getErrorMessage(err, UI_MESSAGES.system.deleteJobTitleFailed));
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
      message.error(getErrorMessage(err, UI_MESSAGES.system.loadHolidaysFailed));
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
      message.error(getErrorMessage(err, UI_MESSAGES.system.saveHolidayFailed));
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
      message.error(getErrorMessage(err, UI_MESSAGES.system.deleteHolidayFailed));
    }
  };

  // ==========================================
  // TAB 3B: WORKING DAY OVERRIDES (LÀM BÙ / HOÁN ĐỔI)
  // ==========================================
  const [overrides, setOverrides] = useState([]);
  const [loadingOverrides, setLoadingOverrides] = useState(false);
  const [overrideModalVisible, setOverrideModalVisible] = useState(false);
  const [overrideForm] = Form.useForm();
  const [overrideSubmitting, setOverrideSubmitting] = useState(false);

  const loadOverrides = async () => {
    setLoadingOverrides(true);
    try {
      const data = await metadataApi.getAllWorkingDayOverrides();
      setOverrides(Array.isArray(data) ? data : []);
    } catch {
      setOverrides([]);
    } finally {
      setLoadingOverrides(false);
    }
  };

  const openCreateOverrideModal = () => {
    overrideForm.resetFields();
    overrideForm.setFieldsValue({ isWorkingDay: true });
    setOverrideModalVisible(true);
  };

  const handleSaveOverride = async () => {
    try {
      const values = await overrideForm.validateFields();
      setOverrideSubmitting(true);
      await metadataApi.upsertWorkingDayOverride({
        workDate: values.workDate,
        isWorkingDay: values.isWorkingDay !== false,
        reason: values.reason?.trim() || '',
      });
      message.success('Đã lưu ngày điều chỉnh lịch làm việc');
      setOverrideModalVisible(false);
      loadOverrides();
    } catch (err) {
      if (err.errorFields) return;
      message.error(getErrorMessage(err, 'Không lưu được ngày điều chỉnh lịch làm việc'));
    } finally {
      setOverrideSubmitting(false);
    }
  };

  const handleDeleteOverride = async (id) => {
    try {
      await metadataApi.deleteWorkingDayOverride(id);
      message.success('Đã xóa ngày điều chỉnh lịch làm việc');
      loadOverrides();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không xóa được ngày điều chỉnh lịch làm việc'));
    }
  };

  // ==========================================
  // TAB 4: OVERTIME RATE POLICIES (HỆ SỐ TĂNG CA)
  // ==========================================
  const [overtimePolicies, setOvertimePolicies] = useState([]);
  const [loadingOvertimePolicies, setLoadingOvertimePolicies] = useState(false);
  const [otModalVisible, setOtModalVisible] = useState(false);
  const [otForm] = Form.useForm();
  const [otSubmitting, setOtSubmitting] = useState(false);
  const selectedOtDayType = Form.useWatch('dayType', otForm);
  const minOtFloor = selectedOtDayType === 'HOLIDAY' ? 3.0 : selectedOtDayType === 'REST_DAY' ? 2.0 : 1.5;

  const loadOvertimePolicies = async () => {
    setLoadingOvertimePolicies(true);
    try {
      const data = await leaveApi.getOvertimePolicies();
      setOvertimePolicies(Array.isArray(data) ? data : []);
    } catch {
      setOvertimePolicies([]);
    } finally {
      setLoadingOvertimePolicies(false);
    }
  };

  const openCreateOtModal = () => {
    otForm.resetFields();
    otForm.setFieldsValue({
      dayType: 'WORKDAY',
      timeBand: 'DAY',
      multiplier: 1.5,
      effectiveFrom: new Date().toISOString().slice(0, 10),
    });
    setOtModalVisible(true);
  };

  const handleSaveOtPolicy = async () => {
    try {
      const values = await otForm.validateFields();
      setOtSubmitting(true);
      await leaveApi.createOvertimePolicy({
        dayType: values.dayType,
        timeBand: values.timeBand || 'DAY',
        multiplier: Number(values.multiplier),
        effectiveFrom: values.effectiveFrom,
        effectiveTo: values.effectiveTo || null,
        sourceNote: values.sourceNote?.trim() || '',
      });
      message.success('Đã thêm mức hệ số tăng ca mới');
      setOtModalVisible(false);
      loadOvertimePolicies();
    } catch (err) {
      if (err.errorFields) return;
      message.error(getErrorMessage(err, 'Không lưu được mức hệ số tăng ca'));
    } finally {
      setOtSubmitting(false);
    }
  };

  // Load all initial data on mount
  useEffect(() => {
    if (canConfig) {
      loadMetadata();
      loadJobTitles();
      loadActivePolicies();
    }
    if (canManageHolidays) loadHolidays();
    if (canManageHolidays || canAssignSchedule) loadOverrides();
    if (canManageOvertimePolicies) loadOvertimePolicies();
  }, []);

  const availableGroupSet = new Set(metadataList.map((item) => item.configGroup).filter(Boolean));
  const availableMetadataGroupOptions = METADATA_GROUP_OPTIONS.filter((opt) => availableGroupSet.has(opt.value));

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

  const overrideColumns = [
    {
      title: 'Ngày áp dụng',
      dataIndex: 'workDate',
      key: 'workDate',
      render: (val) => <span className="font-mono font-medium text-slate-800">{val}</span>,
    },
    {
      title: 'Loại điều chỉnh',
      dataIndex: 'isWorkingDay',
      key: 'isWorkingDay',
      align: 'center',
      render: (isWorking) => (
        isWorking ? <Tag color="blue">Đi làm bù</Tag> : <Tag color="orange">Nghỉ hoán đổi</Tag>
      ),
    },
    {
      title: 'Lý do / Ghi chú',
      dataIndex: 'reason',
      key: 'reason',
      render: (val) => <span className="text-slate-600 text-xs">{val || '—'}</span>,
    },
    ...(canAssignSchedule ? [{
      title: 'Hành động',
      key: 'actions',
      align: 'center',
      render: (_, record) => (
        <Popconfirm
          title="Xác nhận xóa ngày điều chỉnh lịch này?"
          onConfirm={() => handleDeleteOverride(record.id)}
          okText="Xóa"
          cancelText="Hủy"
          okButtonProps={{ danger: true }}
        >
          <Button type="text" aria-label={`Xóa ngày điều chỉnh ${record.workDate}`} icon={<Trash2 size={15} className="text-rose-500" />} />
        </Popconfirm>
      ),
    }] : []),
  ];

  const overtimePolicyColumns = [
    {
      title: 'Loại ngày',
      dataIndex: 'dayType',
      key: 'dayType',
      render: (val) => <span className="font-medium text-slate-800">{getOvertimeDayTypeLabel(val)}</span>,
    },
    {
      title: 'Khung giờ',
      dataIndex: 'timeBand',
      key: 'timeBand',
      align: 'center',
      render: (val) => <Tag color={val === 'NIGHT' ? 'purple' : 'blue'}>{getOvertimeTimeBandLabel(val)}</Tag>,
    },
    {
      title: 'Hệ số tăng ca',
      dataIndex: 'multiplier',
      key: 'multiplier',
      align: 'center',
      render: (val) => <Tag color="magenta" className="font-semibold">x{Number(val).toFixed(2)}</Tag>,
    },
    {
      title: 'Hiệu lực',
      key: 'validity',
      render: (_, record) => (
        <span className="font-mono text-xs text-slate-600">
          {record.effectiveFrom || '—'} &rarr; {record.effectiveTo || 'Vô thời hạn'}
        </span>
      ),
    },
    {
      title: 'Căn cứ / Nguồn',
      dataIndex: 'sourceNote',
      key: 'sourceNote',
      render: (val) => <span className="text-slate-600 text-xs">{val || '—'}</span>,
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
            Quản trị tập trung tham số vận hành, chức danh, lịch nghỉ lễ &amp; đổi lịch làm và hệ số tăng ca.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            icon={<RotateCcw size={15} />}
            onClick={() => {
              if (canConfig) { loadMetadata(); loadJobTitles(); }
              if (canManageHolidays) loadHolidays();
              if (canManageHolidays || canAssignSchedule) loadOverrides();
              if (canManageOvertimePolicies) loadOvertimePolicies();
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
                  {/* Dynamic System Configs (bảng system_configs tách bạch khỏi system_metadata) */}
                  {dynamicConfigs.length > 0 && (
                    <div className="bg-emerald-50/60 border border-emerald-200 rounded-xl p-4 space-y-3">
                      <div className="flex items-center justify-between flex-wrap gap-2">
                        <div className="flex items-center gap-2">
                          <MapPin size={16} className="text-emerald-700" />
                          <span className="font-semibold text-emerald-950 text-sm">
                            Cấu hình động hệ thống (áp dụng tức thì không cần khởi động lại)
                          </span>
                        </div>
                        <Tag color="green">{dynamicConfigs.length} tham số động</Tag>
                      </div>
                      <div className="grid grid-cols-1 gap-2.5">
                        {dynamicConfigs.map((cfg) => {
                          const isSaving = savingDynamicKeys[cfg.configKey] || false;
                          const currentVal = dynamicEditing[cfg.configKey] ?? cfg.configValue;
                          const hasChanged = String(currentVal) !== String(cfg.configValue);
                          return (
                            <div
                              key={cfg.configKey}
                              className="flex flex-col lg:flex-row lg:items-center justify-between p-3.5 bg-white border border-emerald-200/80 rounded-lg gap-3"
                            >
                              <div className="space-y-0.5 flex-1">
                                <div className="flex items-center gap-2 flex-wrap">
                                  {getGroupBadge(cfg.configGroup)}
                                  <span className="font-semibold text-slate-900 text-sm">
                                    {cfg.configName}
                                  </span>
                                </div>
                                <p className="text-xs text-slate-500 leading-relaxed max-w-3xl">
                                  {cfg.description}
                                </p>
                              </div>
                              <div className="flex items-center gap-2.5">
                                {cfg.dataType === 'BOOLEAN' ? (
                                  <Switch
                                    checked={String(currentVal).toLowerCase() === 'true'}
                                    loading={isSaving}
                                    onChange={(checked) => {
                                      const nextVal = checked ? 'true' : 'false';
                                      setDynamicEditing((prev) => ({ ...prev, [cfg.configKey]: nextVal }));
                                      handleSaveDynamicConfig(cfg, nextVal);
                                    }}
                                    checkedChildren="BẬT"
                                    unCheckedChildren="TẮT"
                                  />
                                ) : cfg.dataType === 'NUMBER' ? (
                                  <>
                                    <InputNumber
                                      value={currentVal === '' ? null : Number(currentVal)}
                                      onChange={(v) =>
                                        setDynamicEditing((prev) => ({
                                          ...prev,
                                          [cfg.configKey]: v === null || v === undefined ? '' : String(v),
                                        }))
                                      }
                                      className="w-32"
                                    />
                                    <Button
                                      type="primary"
                                      size="small"
                                      icon={<Save size={14} />}
                                      loading={isSaving}
                                      disabled={!hasChanged}
                                      onClick={() => handleSaveDynamicConfig(cfg)}
                                    >
                                      Lưu
                                    </Button>
                                  </>
                                ) : (
                                  <>
                                    <Input
                                      value={currentVal}
                                      onChange={(e) =>
                                        setDynamicEditing((prev) => ({
                                          ...prev,
                                          [cfg.configKey]: e.target.value,
                                        }))
                                      }
                                      className="w-48"
                                    />
                                    <Button
                                      type="primary"
                                      size="small"
                                      icon={<Save size={14} />}
                                      loading={isSaving}
                                      disabled={!hasChanged}
                                      onClick={() => handleSaveDynamicConfig(cfg)}
                                    >
                                      Lưu
                                    </Button>
                                  </>
                                )}
                              </div>
                            </div>
                          );
                        })}
                      </div>
                    </div>
                  )}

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
                            ...availableMetadataGroupOptions,
                          ]}
                        />
                      </div>
                      <div className="w-full md:w-72">
                        <Input
                          placeholder="Tìm kiếm tham số hoặc mô tả..."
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
                  <span>Lịch nghỉ Lễ &amp; Đổi lịch làm</span>
                  <Badge count={holidays.length + overrides.length} style={{ backgroundColor: '#ec4899' }} />
                </span>
              ),
              children: (
                <div className="space-y-6 pt-2">
                  <div className="space-y-4">
                    <div className="flex justify-between items-center bg-slate-50 p-4 rounded-xl border border-slate-200">
                      <div>
                        <h3 className="font-semibold text-slate-800 text-sm">Lịch Ngày Nghỉ Lễ / Tết Toàn Quốc</h3>
                        <p className="text-xs text-slate-500">Căn cứ tự động miễn trừ chấm công &amp; tính hệ số lương OT Lễ x300%</p>
                      </div>
                      {canManageHolidays && (
                        <Button
                          type="primary"
                          icon={<Plus size={16} />}
                          className="bg-indigo-600"
                          onClick={openCreateHolidayModal}
                        >
                          Thêm ngày nghỉ lễ
                        </Button>
                      )}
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

                  <div className="space-y-4 pt-2 border-t border-slate-200">
                    <div className="flex justify-between items-center bg-slate-50 p-4 rounded-xl border border-slate-200">
                      <div>
                        <h3 className="font-semibold text-slate-800 text-sm">Ngày làm bù / Nghỉ hoán đổi</h3>
                        <p className="text-xs text-slate-500">Điều chỉnh ngày Thứ 7/Chủ nhật đi làm bù hoặc ngày thường nghỉ hoán đổi theo thông báo</p>
                      </div>
                      {canAssignSchedule && (
                        <Button
                          type="primary"
                          icon={<Plus size={16} />}
                          className="bg-slate-800"
                          onClick={openCreateOverrideModal}
                        >
                          Thêm ngày đổi lịch
                        </Button>
                      )}
                    </div>
                    <Table
                      columns={overrideColumns}
                      dataSource={overrides}
                      rowKey="id"
                      loading={loadingOverrides}
                      scroll={{ x: 'max-content' }}
                      locale={{ emptyText: 'Chưa có ngày làm bù hoặc nghỉ hoán đổi nào.' }}
                      pagination={{ pageSize: 10 }}
                      size="middle"
                    />
                  </div>
                </div>
              ),
            },
            {
              key: 'overtime_policies',
              label: (
                <span className="flex items-center gap-2 px-1">
                  <Clock size={16} />
                  <span>Hệ số tăng ca (OT)</span>
                  <Badge count={overtimePolicies.length} style={{ backgroundColor: '#7c3aed' }} />
                </span>
              ),
              children: (
                <div className="space-y-4 pt-2">
                  <div className="flex justify-between items-center bg-slate-50 p-4 rounded-xl border border-slate-200">
                    <div>
                      <h3 className="font-semibold text-slate-800 text-sm">Bảng Hệ số Tăng ca (Ban ngày / Ban đêm)</h3>
                      <p className="text-xs text-slate-500">Áp dụng theo loại ngày (Ngày làm việc, Cuối tuần, Ngày lễ) và thời gian hiệu lực để tính lương OT</p>
                    </div>
                    <Button
                      type="primary"
                      icon={<Plus size={16} />}
                      className="bg-slate-800"
                      onClick={openCreateOtModal}
                    >
                      Thêm mức hệ số OT
                    </Button>
                  </div>
                  <Table
                    columns={overtimePolicyColumns}
                    dataSource={overtimePolicies}
                    rowKey="id"
                    loading={loadingOvertimePolicies}
                    scroll={{ x: 'max-content' }}
                    locale={{ emptyText: 'Chưa có mức hệ số tăng ca nào được cấu hình.' }}
                    pagination={{ pageSize: 10 }}
                    size="middle"
                  />
                </div>
              ),
            },
          ].filter((item) => availableTabs.includes(item.key))}
        />
      </Card>

      {/* MODAL: XÁC NHẬN TRÁCH NHIỆM THAY ĐỔI THAM SỐ HỆ THỐNG */}
      <Modal
        title="Xác nhận trách nhiệm thay đổi tham số hệ thống"
        open={confirmingConfig !== null}
        onOk={handleConfirmSaveConfig}
        onCancel={() => {
          if (!configConfirmSubmitting) {
            setConfirmingConfig(null);
            configConfirmForm.resetFields();
          }
        }}
        confirmLoading={configConfirmSubmitting}
        okText="Xác nhận & Lưu thay đổi"
        cancelText="Hủy"
        okButtonProps={{ className: 'bg-slate-800' }}
        destroyOnHidden
        width={600}
      >
        {confirmingConfig && (
          <div className="space-y-4 mt-3">
            <div className="rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-2.5 text-sm">
              <div className="font-semibold text-slate-800">{confirmingConfig.item.configName}</div>
              <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-slate-600">
                <span>Giá trị thay đổi:</span>
                <span className="rounded bg-slate-200/80 px-2 py-0.5 font-mono font-semibold text-slate-700">
                  {confirmingConfig.oldValue}
                </span>
                <span>&rarr;</span>
                <span className="rounded bg-indigo-100 px-2 py-0.5 font-mono font-semibold text-indigo-800">
                  {confirmingConfig.newValue}
                </span>
              </div>
            </div>

            <Alert
              type="warning"
              showIcon
              className="border-amber-300 bg-amber-50/90"
              message="Cảnh báo ảnh hưởng vận hành & trách nhiệm kiểm toán"
              description="Thay đổi tham số này ảnh hưởng trực tiếp đến chấm công, tính công/lương và câu trả lời của Chatbot AI. Người thao tác chịu hoàn toàn trách nhiệm về tính chính xác của thay đổi này."
            />

            <Form form={configConfirmForm} layout="vertical">
              <Form.Item
                name="reason"
                label="Căn cứ / Lý do thay đổi"
                rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập căn cứ / lý do thay đổi tham số.' }]}
              >
                <Input.TextArea
                  rows={3}
                  maxLength={500}
                  showCount
                  placeholder="VD: Điều chỉnh theo Quyết định số 12/QĐ-BGĐ về thời gian ân hạn đi muộn..."
                />
              </Form.Item>

              <Form.Item
                name="sourcePolicyId"
                label="Liên kết Quy chế / Quyết định gốc (tùy chọn)"
              >
                <Select
                  allowClear
                  showSearch
                  optionFilterProp="label"
                  placeholder="Chọn văn bản quy chế đang áp dụng liên quan (nếu có)"
                  options={activePolicies.map((p) => ({
                    value: p.id,
                    label: `${p.title}${p.effectiveFrom ? ` (Hiệu lực: ${dayjs(p.effectiveFrom).format('DD/MM/YYYY')})` : ''}`,
                  }))}
                />
              </Form.Item>

              <Form.Item name="publishAnnouncement" valuePropName="checked" className="!mb-2">
                <Checkbox>
                  <span className="text-xs text-slate-700">
                    Tự động đăng Thông báo thay đổi tới nhân viên &amp; cập nhật cho Chatbot
                  </span>
                </Checkbox>
              </Form.Item>

              <Form.Item
                name="acknowledgedResponsibility"
                valuePropName="checked"
                rules={[
                  {
                    validator: (_, value) => (value
                      ? Promise.resolve()
                      : Promise.reject(new Error('Bạn phải xác nhận chịu trách nhiệm trước khi lưu thay đổi.'))),
                  },
                ]}
                className="!mb-0"
              >
                <Checkbox>
                  <span className="text-xs font-semibold text-rose-700">
                    Tôi đã kiểm tra kỹ và chịu hoàn toàn trách nhiệm về thay đổi này
                  </span>
                </Checkbox>
              </Form.Item>
            </Form>
          </div>
        )}
      </Modal>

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
            <Col span={24}>
              <Form.Item
                name="level"
                label="Cấp bậc chức danh (1 - 10)"
                rules={[{ required: true, message: 'Chọn cấp bậc' }]}
              >
                <InputNumber min={1} max={10} className="w-full" />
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

      {/* MODAL: NGÀY LÀM BÙ / NGHỈ HOÁN ĐỔI */}
      <Modal
        title="Thêm ngày làm bù / Nghỉ hoán đổi"
        open={overrideModalVisible}
        onOk={handleSaveOverride}
        onCancel={() => setOverrideModalVisible(false)}
        confirmLoading={overrideSubmitting}
        okText="Lưu điều chỉnh"
        cancelText="Hủy"
        destroyOnHidden
      >
        <Form form={overrideForm} layout="vertical" className="mt-4">
          <Form.Item
            name="workDate"
            label="Ngày áp dụng"
            rules={[{ required: true, message: 'Vui lòng chọn ngày áp dụng' }]}
          >
            <Input type="date" />
          </Form.Item>
          <Form.Item
            name="isWorkingDay"
            label="Loại điều chỉnh"
            rules={[{ required: true }]}
          >
            <Select
              options={[
                { value: true, label: 'Đi làm bù (tính là ngày làm việc)' },
                { value: false, label: 'Nghỉ hoán đổi (miễn chấm công)' },
              ]}
            />
          </Form.Item>
          <Form.Item
            name="reason"
            label="Lý do / Căn cứ"
            rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập lý do điều chỉnh' }]}
          >
            <Input.TextArea rows={2} maxLength={500} placeholder="VD: Làm bù Thứ 7 cho ngày nghỉ hoán đổi dịp lễ 30/4..." />
          </Form.Item>
        </Form>
      </Modal>

      {/* MODAL: HỆ SỐ TĂNG CA (OT) */}
      <Modal
        title="Thêm mức hệ số tăng ca (OT)"
        open={otModalVisible}
        onOk={handleSaveOtPolicy}
        onCancel={() => setOtModalVisible(false)}
        confirmLoading={otSubmitting}
        okText="Lưu hệ số OT"
        cancelText="Hủy"
        destroyOnHidden
      >
        <Form form={otForm} layout="vertical" className="mt-4">
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="dayType"
                label="Loại ngày"
                rules={[{ required: true, message: 'Chọn loại ngày' }]}
              >
                <Select options={OVERTIME_DAY_TYPE_OPTIONS} />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                name="timeBand"
                label="Khung giờ"
                rules={[{ required: true, message: 'Chọn khung giờ' }]}
              >
                <Select options={OVERTIME_TIME_BAND_OPTIONS} />
              </Form.Item>
            </Col>
          </Row>
          <Form.Item
            name="multiplier"
            label="Hệ số nhân lương OT"
            rules={[{ required: true, message: 'Nhập hệ số tăng ca' }]}
            extra={`Mức sàn luật định tối thiểu cho loại ngày này: x${minOtFloor.toFixed(1)}`}
          >
            <InputNumber style={{ width: '100%' }} min={minOtFloor} max={10} step={0.1} precision={2} addonAfter="lần" />
          </Form.Item>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="effectiveFrom"
                label="Hiệu lực từ ngày"
                rules={[{ required: true, message: 'Chọn ngày hiệu lực' }]}
              >
                <Input type="date" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item name="effectiveTo" label="Đến ngày (tùy chọn)">
                <Input type="date" />
              </Form.Item>
            </Col>
          </Row>
          <Form.Item
            name="sourceNote"
            label="Căn cứ ban hành"
            rules={[{ required: true, whitespace: true, message: 'Nhập căn cứ ban hành hệ số OT' }]}
          >
            <Input.TextArea rows={2} maxLength={500} placeholder="VD: Quy chế làm thêm giờ ban hành theo QĐ số..." />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
};

export default ManageMetadata;
