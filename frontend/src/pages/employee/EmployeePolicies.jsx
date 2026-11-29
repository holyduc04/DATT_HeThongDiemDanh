import React, { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  App,
  Button,
  Card,
  Checkbox,
  DatePicker,
  Empty,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Select,
  Space,
  Spin,
  Switch,
  Table,
  Tag,
  Tooltip,
  Typography,
  Upload,
} from 'antd';
import dayjs from 'dayjs';
import {
  Download,
  FileCheck,
  FileText,
  Inbox,
  Plus,
  Search,
  ShieldCheck,
  Sliders,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { policyApi } from '../../api/policyApi';
import { useAuth } from '../../context/AuthContext';
import { getPolicyCategoryLabel, getPolicyVisibilityLabel, POLICY_CATEGORY_OPTIONS } from '../../utils/displayLabels';

const { Text, Title, Paragraph } = Typography;

export const EmployeePolicies = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const [form] = Form.useForm();
  const [policies, setPolicies] = useState([]);
  const [permissionOptions, setPermissionOptions] = useState([]);
  const [departmentOptions, setDepartmentOptions] = useState([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [uploadingDoc, setUploadingDoc] = useState(false);
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [searchText, setSearchText] = useState('');
  const [attachment, setAttachment] = useState(null);
  const [extractedInfo, setExtractedInfo] = useState(null);
  const [scanningText, setScanningText] = useState(false);
  const [reviewedHolidays, setReviewedHolidays] = useState([]);
  const [reviewedOverrides, setReviewedOverrides] = useState([]);
  const [syncHolidays, setSyncHolidays] = useState(false);
  const [syncOverrides, setSyncOverrides] = useState(false);

  const visibility = Form.useWatch('visibility', form);
  const syncOperational = Form.useWatch('syncOperationalParameters', form);
  const canManage = hasPermission('policy:manage');

  const loadPolicies = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await policyApi.list();
      setPolicies(Array.isArray(data) ? data : []);
    } catch {
      setPolicies([]);
      setError('Không tải được danh sách chính sách trong phạm vi tài khoản được xem.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadPolicies();
  }, [loadPolicies]);

  const openCreate = () => {
    setEditing(null);
    setAttachment(null);
    setExtractedInfo(null);
    setReviewedHolidays([]);
    setReviewedOverrides([]);
    setSyncHolidays(false);
    setSyncOverrides(false);
    form.resetFields();
    form.setFieldsValue({
      visibility: 'PUBLIC',
      active: true,
      category: 'CHẤM CÔNG',
      syncOperationalParameters: false,
      gracePeriodMinutes: null,
      penaltyAmount: null,
      standardWorkHours: null,
      otRateNormal: null,
    });
    setModalOpen(true);
  };

  const openEdit = (policy) => {
    setEditing(policy);
    setExtractedInfo(null);
    const existingHolidays = Array.isArray(policy.holidays) ? policy.holidays.map((h) => ({
      holidayName: h.holidayName || policy.title || '',
      startDate: h.startDate || null,
      endDate: h.endDate || h.startDate || null,
      payMultiplier: h.payMultiplier ?? 3.0,
    })) : [];
    const existingOverrides = Array.isArray(policy.workingDayOverrides) ? policy.workingDayOverrides.map((o) => ({
      workDate: o.workDate || null,
      isWorkingDay: o.isWorkingDay !== false,
      reason: o.reason || '',
    })) : [];
    setReviewedHolidays(existingHolidays);
    setReviewedOverrides(existingOverrides);
    setSyncHolidays(existingHolidays.length > 0);
    setSyncOverrides(existingOverrides.length > 0);
    setAttachment(
      policy.attachmentUrl
        ? {
            url: policy.attachmentUrl,
            name: policy.attachmentName || 'Tài liệu đính kèm',
            type: policy.fileType || 'Văn bản',
          }
        : null
    );
    form.setFieldsValue({
      ...policy,
      active: policy.active,
      syncOperationalParameters: false,
      gracePeriodMinutes: policy.gracePeriodMinutes ?? null,
      penaltyAmount: policy.penaltyAmount ?? null,
      standardWorkHours: policy.standardWorkHours ?? null,
      otRateNormal: policy.otRateNormal ?? null,
      effectiveFrom: policy.effectiveFrom ? dayjs(policy.effectiveFrom) : null,
      effectiveTo: policy.effectiveTo ? dayjs(policy.effectiveTo) : null,
    });
    setModalOpen(true);
  };

  const handleDocumentUpload = async (file) => {
    const validExtensions = ['.pdf', '.doc', '.docx'];
    const fileName = file.name.toLowerCase();
    const isValid = validExtensions.some((ext) => fileName.endsWith(ext));
    if (!isValid) {
      message.error('Vui lòng chỉ tải lên tệp PDF hoặc tài liệu Word (.docx, .doc).');
      return false;
    }

    if (file.size > 20 * 1024 * 1024) {
      message.error('Dung lượng tệp không được vượt quá 20MB.');
      return false;
    }

    setUploadingDoc(true);
    try {
      const res = await policyApi.uploadDocument(file);
      message.success('Đã tải lên và bóc tách nội dung văn bản thành công!');

      setAttachment({
        url: res.fileUrl,
        name: res.fileName,
        type: res.fileType,
      });

      // Auto populate fields
      const currentValues = form.getFieldsValue();
      if (!currentValues.title) {
        const cleanName = res.fileName.replace(/\.[^/.]+$/, '').replace(/[_-]/g, ' ');
        form.setFieldValue('title', cleanName);
      }
      if (res.detectedCategory) {
        form.setFieldValue('category', res.detectedCategory);
      }
      if (res.extractedText) {
        form.setFieldValue('content', res.extractedText);
        if (!currentValues.summary) {
          const firstPara = res.extractedText.slice(0, 200).replace(/\s+/g, ' ').trim();
          form.setFieldValue('summary', firstPara ? `${firstPara}...` : '');
        }
      }

      // Populate suggested holidays & make-up working days for HR review (NOT saved yet)
      if (Array.isArray(res.suggestedHolidays) && res.suggestedHolidays.length > 0) {
        setReviewedHolidays(res.suggestedHolidays.map((h) => ({
          holidayName: h.holidayName || form.getFieldValue('title') || 'Nghỉ lễ theo thông báo',
          startDate: h.startDate || null,
          endDate: h.endDate || h.startDate || null,
          payMultiplier: h.payMultiplier ?? 3.0,
        })));
        setSyncHolidays(true);
      }
      if (Array.isArray(res.suggestedWorkingDayOverrides) && res.suggestedWorkingDayOverrides.length > 0) {
        setReviewedOverrides(res.suggestedWorkingDayOverrides.map((o) => ({
          workDate: o.workDate || null,
          isWorkingDay: o.isWorkingDay !== false,
          reason: o.reason || 'Lịch đi làm bù theo thông báo',
        })));
        setSyncOverrides(true);
      }

      // Populate detected parameters
      const hasDetected = res.suggestedGracePeriodMinutes != null ||
                          res.suggestedPenaltyAmount != null ||
                          res.suggestedStandardWorkHours != null ||
                          res.suggestedOtRateNormal != null;

      if (hasDetected) {
        form.setFieldsValue({
          gracePeriodMinutes: res.suggestedGracePeriodMinutes ?? null,
          penaltyAmount: res.suggestedPenaltyAmount ?? null,
          standardWorkHours: res.suggestedStandardWorkHours ?? null,
          otRateNormal: res.suggestedOtRateNormal ?? null,
          syncOperationalParameters: false,
        });
        setExtractedInfo({
          category: res.detectedCategory,
          grace: res.suggestedGracePeriodMinutes,
          penalty: res.suggestedPenaltyAmount,
          workHours: res.suggestedStandardWorkHours,
          ot: res.suggestedOtRateNormal,
          isGraceDoc: Boolean(res.isGracePeriodFromDocument),
          isPenaltyDoc: Boolean(res.isPenaltyAmountFromDocument),
          isWorkHoursDoc: Boolean(res.isStandardWorkHoursFromDocument),
          isOtRateDoc: Boolean(res.isOtRateNormalFromDocument),
        });
      }
    } catch (err) {
      message.error(err.response?.data?.message || err.message || 'Không thể trích xuất tệp tài liệu.');
    } finally {
      setUploadingDoc(false);
    }
    return false;
  };

  const handleRemoveAttachment = () => {
    setAttachment(null);
  };

  const handleScanText = async () => {
    const text = form.getFieldValue('content');
    if (!text || !text.trim()) {
      message.warning('Vui lòng nhập nội dung quy chế trước khi quét tham số.');
      return;
    }
    setScanningText(true);
    try {
      const res = await policyApi.extractParameters(text);
      if (res.detectedCategory) {
        form.setFieldValue('category', res.detectedCategory);
      }
      const suggestedHols = Array.isArray(res.suggestedHolidays) ? res.suggestedHolidays : [];
      const suggestedOvs = Array.isArray(res.suggestedWorkingDayOverrides) ? res.suggestedWorkingDayOverrides : [];
      if (suggestedHols.length > 0) {
        setReviewedHolidays(suggestedHols.map((h) => ({
          holidayName: h.holidayName || form.getFieldValue('title') || 'Nghỉ lễ theo thông báo',
          startDate: h.startDate || null,
          endDate: h.endDate || h.startDate || null,
          payMultiplier: h.payMultiplier ?? 3.0,
        })));
        setSyncHolidays(true);
      }
      if (suggestedOvs.length > 0) {
        setReviewedOverrides(suggestedOvs.map((o) => ({
          workDate: o.workDate || null,
          isWorkingDay: o.isWorkingDay !== false,
          reason: o.reason || 'Lịch đi làm bù theo thông báo',
        })));
        setSyncOverrides(true);
      }

      const hasDetected = res.suggestedGracePeriodMinutes != null ||
                          res.suggestedPenaltyAmount != null ||
                          res.suggestedStandardWorkHours != null ||
                          res.suggestedOtRateNormal != null;

      if (hasDetected) {
        form.setFieldsValue({
          gracePeriodMinutes: res.suggestedGracePeriodMinutes ?? null,
          penaltyAmount: res.suggestedPenaltyAmount ?? null,
          standardWorkHours: res.suggestedStandardWorkHours ?? null,
          otRateNormal: res.suggestedOtRateNormal ?? null,
          syncOperationalParameters: false,
        });
        setExtractedInfo({
          category: res.detectedCategory,
          grace: res.suggestedGracePeriodMinutes,
          penalty: res.suggestedPenaltyAmount,
          workHours: res.suggestedStandardWorkHours,
          ot: res.suggestedOtRateNormal,
          isGraceDoc: Boolean(res.isGracePeriodFromDocument),
          isPenaltyDoc: Boolean(res.isPenaltyAmountFromDocument),
          isWorkHoursDoc: Boolean(res.isStandardWorkHoursFromDocument),
          isOtRateDoc: Boolean(res.isOtRateNormalFromDocument),
        });
      }

      if (hasDetected || suggestedHols.length > 0 || suggestedOvs.length > 0) {
        const parts = [];
        if (hasDetected) parts.push('tham số vận hành');
        if (suggestedHols.length > 0) parts.push(`${suggestedHols.length} kỳ nghỉ lễ`);
        if (suggestedOvs.length > 0) parts.push(`${suggestedOvs.length} ngày làm bù`);
        message.success(`AI đã bóc tách ${parts.join(', ')} — vui lòng xem review & chỉnh sửa trước khi lưu!`);
      } else {
        message.info('Không phát hiện thấy tham số vận hành, lịch nghỉ lễ hoặc ngày làm bù trong văn bản này.');
      }
    } catch (err) {
      message.error(err.response?.data?.message || 'Lỗi khi phân tích nội dung văn bản.');
    } finally {
      setScanningText(false);
    }
  };

  const save = async (values) => {
    setSaving(true);
    try {
      const payload = {
        ...values,
        syncOperationalParameters: Boolean(values.syncOperationalParameters),
        gracePeriodMinutes: values.gracePeriodMinutes != null ? Number(values.gracePeriodMinutes) : null,
        penaltyAmount: values.penaltyAmount != null ? Number(values.penaltyAmount) : null,
        standardWorkHours: values.standardWorkHours != null ? Number(values.standardWorkHours) : null,
        otRateNormal: values.otRateNormal != null ? Number(values.otRateNormal) : null,
        attachmentUrl: attachment?.url || null,
        attachmentName: attachment?.name || null,
        fileType: attachment?.type || null,
        effectiveFrom: values.effectiveFrom?.format('YYYY-MM-DD') || null,
        effectiveTo: values.effectiveTo?.format('YYYY-MM-DD') || null,
        requiredPermission: values.visibility === 'PRIVATE' ? values.requiredPermission : null,
        departmentId: values.visibility === 'PRIVATE' ? values.departmentId || null : null,
        syncHolidays: Boolean(syncHolidays),
        holidays: syncHolidays
          ? reviewedHolidays
              .filter((h) => h.startDate)
              .map((h) => ({
                holidayName: h.holidayName || values.title,
                startDate: h.startDate,
                endDate: h.endDate || h.startDate,
                payMultiplier: h.payMultiplier != null ? Number(h.payMultiplier) : 3.0,
              }))
          : [],
        syncWorkingDayOverrides: Boolean(syncOverrides),
        workingDayOverrides: syncOverrides
          ? reviewedOverrides
              .filter((o) => o.workDate)
              .map((o) => ({
                workDate: o.workDate,
                isWorkingDay: o.isWorkingDay !== false,
                reason: o.reason || `Lịch làm bù từ ${values.title}`,
              }))
          : [],
      };

      if (editing) {
        await policyApi.update(editing.id, payload);
      } else {
        await policyApi.create(payload);
      }

      const syncNotice = payload.syncOperationalParameters
        ? ' và tự động cập nhật Cấu hình hệ thống (Linh hoạt đầu giờ, Tiền phạt)'
        : '';
      message.success(
        editing
          ? `Đã cập nhật chính sách${syncNotice}.`
          : `Đã tạo chính sách${syncNotice} và lập chỉ mục AI.`
      );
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

  const filteredPolicies = policies.filter((p) => {
    if (!searchText) return true;
    const query = searchText.toLowerCase();
    return (
      p.title?.toLowerCase().includes(query) ||
      p.category?.toLowerCase().includes(query) ||
      p.summary?.toLowerCase().includes(query)
    );
  });

  const columns = [
    {
      title: 'Tên chính sách & Nhóm',
      key: 'title',
      width: 280,
      render: (_, policy) => (
        <div className="space-y-1">
          <Text strong className="text-slate-800 text-sm block">
            {policy.title}
          </Text>
          <div className="flex flex-wrap items-center gap-1.5">
            <Tag color="blue" className="text-xs font-normal">
              {getPolicyCategoryLabel(policy.category)}
            </Tag>
            {policy.active ? (
              <Tag color="success" className="text-xs font-normal">
                Áp dụng
              </Tag>
            ) : (
              <Tag color="default" className="text-xs font-normal">
                Tạm ngừng
              </Tag>
            )}
          </div>
        </div>
      ),
    },
    {
      title: 'Tóm tắt nội dung',
      dataIndex: 'summary',
      key: 'summary',
      width: 320,
      render: (value) => (
        <Paragraph
          ellipsis={{ rows: 2, tooltip: value || '' }}
          className="!mb-0 text-slate-600 text-xs"
        >
          {value || 'Chưa có tóm tắt'}
        </Paragraph>
      ),
    },
    {
      title: 'Tài liệu đính kèm',
      key: 'attachment',
      width: 200,
      render: (_, policy) => {
        if (!policy.attachmentUrl) {
          return <Text type="secondary" className="text-xs italic">Không có</Text>;
        }
        const isPdf = policy.fileType?.includes('pdf') || policy.attachmentName?.endsWith('.pdf');
        return (
          <Button
            type="link"
            size="small"
            className="p-0 flex items-center gap-1.5 text-blue-600 hover:text-blue-800"
            onClick={() => window.open(policy.attachmentUrl, '_blank')}
            icon={<Download size={14} />}
          >
            <span className="truncate max-w-[140px]" title={policy.attachmentName || 'Tải tài liệu'}>
              {policy.attachmentName || (isPdf ? 'Văn bản PDF' : 'Tài liệu đính kèm')}
            </span>
          </Button>
        );
      },
    },
    {
      title: 'Phạm vi',
      dataIndex: 'visibility',
      key: 'visibility',
      width: 130,
      render: (value) => (
        <Tag color={value === 'PUBLIC' ? 'green' : 'gold'}>
          {getPolicyVisibilityLabel(value)}
        </Tag>
      ),
    },
    {
      title: 'Hiệu lực',
      key: 'validity',
      width: 170,
      render: (_, policy) => {
        if (!policy.effectiveFrom && !policy.effectiveTo) {
          return <Text type="secondary" className="text-xs">Không thời hạn</Text>;
        }
        return (
          <Text className="text-xs text-slate-600">
            {policy.effectiveFrom ? dayjs(policy.effectiveFrom).format('DD/MM/YYYY') : '—'}
            {' → '}
            {policy.effectiveTo ? dayjs(policy.effectiveTo).format('DD/MM/YYYY') : 'Vô thời hạn'}
          </Text>
        );
      },
    },
    ...(canManage
      ? [
          {
            title: 'Thao tác',
            key: 'actions',
            width: 140,
            fixed: 'right',
            render: (_, policy) => (
              <Space orientation="horizontal" size="small">
                <Button size="small" onClick={() => { openEdit(policy); openManagement(); }}>
                  Sửa
                </Button>
                <Popconfirm
                  title="Ngừng áp dụng chính sách này?"
                  description="AI Chatbot sẽ không trích dẫn chính sách này nữa."
                  okText="Ngừng áp dụng"
                  cancelText="Hủy"
                  okButtonProps={{ danger: true }}
                  onConfirm={() => deactivate(policy.id)}
                >
                  <Button size="small" danger>
                    Ngừng
                  </Button>
                </Popconfirm>
              </Space>
            ),
          },
        ]
      : []),
  ];

  return (
    <div className="mx-auto max-w-7xl space-y-5 p-4 sm:p-6">
      {/* Header bar */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <Title level={3} className="!mb-1">
            Chính sách & Quy chế Công ty
          </Title>
          <Text type="secondary" className="text-xs sm:text-sm">
            Quản lý văn bản quy chế, tự động bóc tách tham số và đồng bộ cấu hình chấm công & AI Chatbot.
          </Text>
        </div>
        <div className="flex items-center gap-2">
          <Input
            placeholder="Tìm theo tên hoặc nhóm..."
            prefix={<Search size={16} className="text-slate-400" />}
            value={searchText}
            onChange={(e) => setSearchText(e.target.value)}
            allowClear
            className="w-64"
          />
          {canManage && (
            <Button
              type="primary"
              icon={<Plus size={16} />}
              onClick={() => {
                openCreate();
                openManagement();
              }}
            >
              Tạo chính sách
            </Button>
          )}
        </div>
      </div>

      {error && <Alert type="error" showIcon message={error} />}

      {/* Main Table Card */}
      <Card className="shadow-sm border-slate-200" bodyStyle={{ padding: 0 }}>
        {policies.length === 0 && !loading ? (
          <div className="py-12">
            <Empty
              image={<FileText size={48} className="mx-auto text-slate-300" />}
              description="Chưa có chính sách hoặc quy chế nào khả dụng"
            />
          </div>
        ) : (
          <Table
            rowKey="id"
            loading={loading}
            columns={columns}
            dataSource={filteredPolicies}
            scroll={{ x: 1080 }}
            pagination={{
              pageSize: 10,
              showSizeChanger: true,
              pageSizeOptions: ['10', '20', '50'],
              showTotal: (total) => `Tổng cộng ${total} chính sách`,
            }}
            expandable={{
              expandedRowRender: (policy) => (
                <div className="bg-slate-50 p-4 rounded-md border border-slate-200 space-y-3">
                  <div className="flex items-center justify-between border-b pb-2 border-slate-200">
                    <Text strong className="text-slate-700">
                      Nội dung chi tiết quy chế / chính sách:
                    </Text>
                    {policy.attachmentUrl && (
                      <Button
                        type="link"
                        size="small"
                        icon={<Download size={14} />}
                        onClick={() => window.open(policy.attachmentUrl, '_blank')}
                      >
                        Tải văn bản gốc ({policy.attachmentName || 'Tài liệu'})
                      </Button>
                    )}
                  </div>
                  <div
                    className="whitespace-pre-wrap break-words text-slate-700 text-sm leading-relaxed max-h-96 overflow-y-auto"
                    aria-label={`Nội dung ${policy.title}`}
                  >
                    {policy.content || 'Chưa có nội dung văn bản.'}
                  </div>
                </div>
              ),
            }}
          />
        )}
      </Card>

      {canManage && (
        <Card size="small" className="border-indigo-100 bg-indigo-50/50">
          <Space>
            <ShieldCheck size={18} className="text-indigo-600 flex-shrink-0" />
            <Text type="secondary" className="text-xs">
              Mỗi khi thêm hoặc cập nhật chính sách, hệ thống tự động bóc tách các tham số vận hành (linh hoạt đầu giờ, tiền phạt) để cập nhật logic chấm công và tạo Vector Embedding cho trợ lý AI giải đáp theo thời gian thực.
            </Text>
          </Space>
        </Card>
      )}

      {/* Create / Edit Modal */}
      <Modal
        title={editing ? 'Cập nhật chính sách & quy chế' : 'Thêm mới chính sách & quy chế'}
        open={modalOpen}
        onCancel={() => setModalOpen(false)}
        onOk={() => form.submit()}
        confirmLoading={saving}
        okText="Lưu & Áp dụng chính sách"
        cancelText="Hủy"
        destroyOnHidden
        width={780}
      >
        <Form form={form} layout="vertical" onFinish={save}>
          {/* Document Upload Area */}
          <div className="mb-4 p-4 border border-dashed border-indigo-200 bg-indigo-50/30 rounded-lg">
            <Text strong className="text-slate-700 block mb-1">
              Đính kèm tệp văn bản quy chế (PDF hoặc Word):
            </Text>
            <Text type="secondary" className="text-xs block mb-3">
              Tải lên tài liệu chính sách (.pdf, .docx, .doc). Hệ thống sẽ tự động bóc tách nội dung văn bản, nhận diện nhóm và trích xuất các tham số chấm công bên dưới.
            </Text>

            {attachment ? (
              <div className="flex items-center justify-between p-3 bg-white border border-slate-200 rounded-md">
                <div className="flex items-center gap-2 overflow-hidden">
                  <FileCheck size={20} className="text-emerald-600 flex-shrink-0" />
                  <div className="truncate">
                    <Text strong className="text-sm block truncate">
                      {attachment.name}
                    </Text>
                    <Text type="secondary" className="text-xs">
                      Đã trích xuất nội dung và sẵn sàng lưu trữ
                    </Text>
                  </div>
                </div>
                <Space>
                  <Button
                    type="link"
                    size="small"
                    icon={<Download size={14} />}
                    onClick={() => window.open(attachment.url, '_blank')}
                  >
                    Xem
                  </Button>
                  <Tooltip title="Xóa tệp đính kèm">
                    <Button
                      type="text"
                      danger
                      size="small"
                      icon={<Trash2 size={14} />}
                      onClick={handleRemoveAttachment}
                    />
                  </Tooltip>
                </Space>
              </div>
            ) : (
              <Spin spinning={uploadingDoc} tip="Đang tải lên và trích xuất nội dung văn bản...">
                <Upload.Dragger
                  name="file"
                  multiple={false}
                  showUploadList={false}
                  beforeUpload={handleDocumentUpload}
                  accept=".pdf,.doc,.docx,application/pdf,application/msword,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                  className="bg-white hover:border-indigo-400"
                >
                  <p className="ant-upload-drag-icon text-indigo-500 mb-2">
                    <Inbox size={36} className="mx-auto" />
                  </p>
                  <p className="ant-upload-text text-sm font-medium text-slate-700">
                    Kéo thả tệp PDF hoặc Word vào đây, hoặc nhấn để duyệt tệp
                  </p>
                  <p className="ant-upload-hint text-xs text-slate-400">
                    Hỗ trợ tệp định dạng .PDF, .DOCX, dung lượng tối đa 20MB
                  </p>
                </Upload.Dragger>
              </Spin>
            )}

          </div>

          <Form.Item
            name="title"
            label="Tên chính sách"
            rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập tên chính sách.' }]}
          >
            <Input maxLength={200} showCount placeholder="Ví dụ: Quy chế Kiểm soát Thời gian Làm việc, Đi muộn và Làm thêm giờ (OT)" />
          </Form.Item>

          <div className="grid gap-4 sm:grid-cols-2">
            <Form.Item
              name="category"
              label="Nhóm chính sách"
              rules={[{ required: true, message: 'Vui lòng chọn nhóm chính sách.' }]}
            >
              <Select
                options={POLICY_CATEGORY_OPTIONS}
                placeholder="Chọn nhóm chính sách"
              />
            </Form.Item>

            <Form.Item
              name="visibility"
              label="Phạm vi hiển thị"
              rules={[{ required: true }]}
            >
              <Select
                options={[
                  { value: 'PUBLIC', label: getPolicyVisibilityLabel('PUBLIC') },
                  { value: 'PRIVATE', label: getPolicyVisibilityLabel('PRIVATE') },
                ]}
              />
            </Form.Item>
          </div>

          <Form.Item name="summary" label="Tóm tắt ngắn gọn">
            <Input.TextArea
              rows={2}
              maxLength={500}
              showCount
              placeholder="Tóm tắt nội dung chính để hiển thị nhanh trên bảng danh sách..."
            />
          </Form.Item>

          <div className="flex items-center justify-between mb-1">
            <span className="font-semibold text-slate-700 text-sm">
              <span className="text-rose-500 mr-1">*</span>Nội dung chi tiết quy chế:
            </span>
            <Button
              type="dashed"
              size="small"
              icon={<Sparkles size={14} className="text-indigo-600" />}
              loading={scanningText}
              onClick={handleScanText}
              className="border-indigo-300 text-indigo-700 hover:text-indigo-800 hover:border-indigo-500 text-xs"
            >
              AI Quét tham số từ văn bản
            </Button>
          </div>
          <Form.Item
            name="content"
            noStyle
            rules={[{ required: true, whitespace: true, message: 'Nội dung quy chế không được để trống.' }]}
          >
            <Input.TextArea
              rows={7}
              placeholder="Nhập hoặc dán nội dung chi tiết quy chế tại đây, hoặc tải tệp PDF/Word ở trên để tự động điền..."
            />
          </Form.Item>
          <div className="text-[11px] text-slate-400 mt-1 mb-3">
            Nội dung này được dùng để huấn luyện và trả lời thắc mắc của nhân viên qua AI Chatbot.
          </div>

          {/* Hộp xác nhận tham số AI đề xuất (Human-in-the-Loop) */}
          {(extractedInfo || editing?.gracePeriodMinutes != null || editing?.penaltyAmount != null) && (
            <div className="my-4 rounded-xl border border-indigo-200 bg-indigo-50/40 p-4 shadow-sm">
              <div className="flex items-center justify-between mb-3">
                <div className="flex items-center gap-2">
                  <Sparkles size={18} className="text-indigo-600" />
                  <Text strong className="text-slate-800 text-sm">
                    Tham số chấm công & chế tài được phát hiện
                  </Text>
                </div>
                <Tag color="blue" className="text-xs">
                  AI Đề xuất
                </Tag>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 mb-3">
                <div>
                  <div className="flex items-center justify-between gap-1 mb-1">
                    <Text type="secondary" className="text-xs">
                      Linh hoạt đầu giờ:
                    </Text>
                    {extractedInfo && (
                      <Tag
                        color={extractedInfo.isGraceDoc ? 'success' : 'default'}
                        className="text-[10px] leading-tight px-1.5 py-0 mr-0"
                      >
                        {extractedInfo.isGraceDoc ? 'Trích xuất từ tài liệu' : 'Giữ nguyên cấu hình hiện tại'}
                      </Tag>
                    )}
                  </div>
                  <Form.Item name="gracePeriodMinutes" noStyle>
                    <InputNumber
                      placeholder="Chưa có"
                      addonAfter="phút"
                      min={0}
                      max={120}
                      className="w-full"
                    />
                  </Form.Item>
                </div>
                <div>
                  <div className="flex items-center justify-between gap-1 mb-1">
                    <Text type="secondary" className="text-xs">
                      Mức phạt đi muộn:
                    </Text>
                    {extractedInfo && (
                      <Tag
                        color={extractedInfo.isPenaltyDoc ? 'success' : 'default'}
                        className="text-[10px] leading-tight px-1.5 py-0 mr-0"
                      >
                        {extractedInfo.isPenaltyDoc ? 'Trích xuất từ tài liệu' : 'Giữ nguyên cấu hình hiện tại'}
                      </Tag>
                    )}
                  </div>
                  <Form.Item name="penaltyAmount" noStyle>
                    <InputNumber
                      placeholder="Chưa có"
                      addonAfter="VNĐ"
                      min={0}
                      step={10000}
                      formatter={(value) => `${value}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}
                      parser={(value) => value.replace(/\$\s?|(,*)/g, '')}
                      className="w-full"
                    />
                  </Form.Item>
                </div>
                <div>
                  <div className="flex items-center justify-between gap-1 mb-1">
                    <Text type="secondary" className="text-xs">
                      Giờ làm chuẩn:
                    </Text>
                    {extractedInfo && (
                      <Tag
                        color={extractedInfo.isWorkHoursDoc ? 'success' : 'default'}
                        className="text-[10px] leading-tight px-1.5 py-0 mr-0"
                      >
                        {extractedInfo.isWorkHoursDoc ? 'Trích xuất từ tài liệu' : 'Giữ nguyên cấu hình hiện tại'}
                      </Tag>
                    )}
                  </div>
                  <Form.Item name="standardWorkHours" noStyle>
                    <InputNumber
                      placeholder="Chưa có"
                      addonAfter="giờ/ngày"
                      min={1}
                      max={24}
                      step={0.5}
                      className="w-full"
                    />
                  </Form.Item>
                </div>
                <div>
                  <div className="flex items-center justify-between gap-1 mb-1">
                    <Text type="secondary" className="text-xs">
                      Hệ số OT thường:
                    </Text>
                    {extractedInfo && (
                      <Tag
                        color={extractedInfo.isOtRateDoc ? 'success' : 'default'}
                        className="text-[10px] leading-tight px-1.5 py-0 mr-0"
                      >
                        {extractedInfo.isOtRateDoc ? 'Trích xuất từ tài liệu' : 'Giữ nguyên cấu hình hiện tại'}
                      </Tag>
                    )}
                  </div>
                  <Form.Item name="otRateNormal" noStyle>
                    <InputNumber
                      placeholder="Chưa có"
                      addonAfter="x"
                      min={1}
                      max={5}
                      step={0.1}
                      className="w-full"
                    />
                  </Form.Item>
                </div>
              </div>

              {/* Human confirmation toggle */}
              <div className="pt-2 border-t border-indigo-100 flex items-start gap-3">
                <Form.Item name="syncOperationalParameters" valuePropName="checked" noStyle>
                  <Checkbox className="mt-0.5">
                    <span className="font-semibold text-slate-800 text-xs">
                      Xác nhận đồng bộ các giá trị này vào Cấu hình hệ thống (system_metadata)
                    </span>
                  </Checkbox>
                </Form.Item>
              </div>
              <p className="text-[11px] text-slate-500 mt-1 pl-6">
                Nếu không tích chọn, tham số chỉ lưu để tham khảo trong nội dung quy chế này và không làm thay đổi logic tính công của hệ thống.
              </p>
            </div>
          )}

          {/* Hộp review & chỉnh sửa Lịch nghỉ lễ (public_holidays) */}
          <div className="my-4 rounded-xl border border-emerald-200 bg-emerald-50/40 p-4 shadow-sm">
            <div className="flex flex-wrap items-center justify-between gap-2 mb-3">
              <div className="flex items-center gap-2">
                <Sparkles size={16} className="text-emerald-600" />
                <Text strong className="text-slate-800 text-sm">
                  Lịch nghỉ Lễ / Tết hưởng nguyên lương
                </Text>
                <Tag color="green" className="text-[11px] font-mono">
                  Bảng: public_holidays
                </Tag>
              </div>
              <Button
                size="small"
                icon={<Plus size={13} />}
                onClick={() => {
                  setReviewedHolidays((prev) => [
                    ...prev,
                    {
                      holidayName: form.getFieldValue('title') || 'Nghỉ lễ theo thông báo',
                      startDate: dayjs().format('YYYY-MM-DD'),
                      endDate: dayjs().format('YYYY-MM-DD'),
                      payMultiplier: 3.0,
                    },
                  ]);
                  setSyncHolidays(true);
                }}
              >
                Thêm kỳ nghỉ lễ
              </Button>
            </div>

            {reviewedHolidays.length === 0 ? (
              <Text type="secondary" className="text-xs block mb-2">
                Chưa có kỳ nghỉ lễ nào được nhận diện. Bấm &ldquo;AI Quét tham số từ văn bản&rdquo; hoặc &ldquo;Thêm kỳ nghỉ lễ&rdquo; để khai báo.
              </Text>
            ) : (
              <div className="space-y-2 mb-3">
                {reviewedHolidays.map((item, idx) => (
                  <div
                    key={`hol-${idx}`}
                    className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-center bg-white p-2 rounded-lg border border-emerald-100"
                  >
                    <div className="sm:col-span-4">
                      <Input
                        size="small"
                        value={item.holidayName}
                        placeholder="Tên kỳ nghỉ lễ"
                        onChange={(e) => {
                          const val = e.target.value;
                          setReviewedHolidays((prev) => prev.map((row, i) => (i === idx ? { ...row, holidayName: val } : row)));
                        }}
                      />
                    </div>
                    <div className="sm:col-span-3">
                      <DatePicker
                        size="small"
                        className="w-full"
                        format="DD/MM/YYYY"
                        placeholder="Từ ngày"
                        value={item.startDate ? dayjs(item.startDate) : null}
                        onChange={(d) => {
                          const str = d ? d.format('YYYY-MM-DD') : null;
                          setReviewedHolidays((prev) => prev.map((row, i) => (i === idx ? { ...row, startDate: str, endDate: row.endDate || str } : row)));
                        }}
                      />
                    </div>
                    <div className="sm:col-span-3">
                      <DatePicker
                        size="small"
                        className="w-full"
                        format="DD/MM/YYYY"
                        placeholder="Đến ngày"
                        value={item.endDate ? dayjs(item.endDate) : null}
                        onChange={(d) => {
                          const str = d ? d.format('YYYY-MM-DD') : null;
                          setReviewedHolidays((prev) => prev.map((row, i) => (i === idx ? { ...row, endDate: str } : row)));
                        }}
                      />
                    </div>
                    <div className="sm:col-span-1">
                      <InputNumber
                        size="small"
                        min={1}
                        max={5}
                        step={0.5}
                        value={item.payMultiplier ?? 3.0}
                        className="w-full"
                        onChange={(val) => {
                          setReviewedHolidays((prev) => prev.map((row, i) => (i === idx ? { ...row, payMultiplier: val } : row)));
                        }}
                      />
                    </div>
                    <div className="sm:col-span-1 flex justify-end">
                      <Button
                        size="small"
                        type="text"
                        danger
                        icon={<Trash2 size={14} />}
                        onClick={() => setReviewedHolidays((prev) => prev.filter((_, i) => i !== idx))}
                      />
                    </div>
                  </div>
                ))}
              </div>
            )}

            <div className="pt-2 border-t border-emerald-100">
              <Checkbox checked={syncHolidays} onChange={(e) => setSyncHolidays(e.target.checked)}>
                <span className="font-semibold text-slate-800 text-xs">
                  Xác nhận đồng bộ danh sách trên vào bảng Ngày nghỉ lễ (public_holidays) & tự động hoàn phép nếu trùng đơn cũ
                </span>
              </Checkbox>
            </div>
          </div>

          {/* Hộp review & chỉnh sửa Lịch làm bù / làm việc Thứ 7 (working_day_overrides) */}
          <div className="my-4 rounded-xl border border-amber-200 bg-amber-50/40 p-4 shadow-sm">
            <div className="flex flex-wrap items-center justify-between gap-2 mb-3">
              <div className="flex items-center gap-2">
                <Sliders size={16} className="text-amber-600" />
                <Text strong className="text-slate-800 text-sm">
                  Lịch đi làm bù / làm việc Thứ 7
                </Text>
                <Tag color="gold" className="text-[11px] font-mono">
                  Bảng: working_day_overrides
                </Tag>
              </div>
              <Button
                size="small"
                icon={<Plus size={13} />}
                onClick={() => {
                  setReviewedOverrides((prev) => [
                    ...prev,
                    {
                      workDate: dayjs().format('YYYY-MM-DD'),
                      isWorkingDay: true,
                      reason: 'Đi làm bù Thứ 7 theo thông báo',
                    },
                  ]);
                  setSyncOverrides(true);
                }}
              >
                Thêm ngày làm bù
              </Button>
            </div>

            {reviewedOverrides.length === 0 ? (
              <Text type="secondary" className="text-xs block mb-2">
                Chưa có ngày làm bù / làm việc Thứ 7 nào được nhận diện.
              </Text>
            ) : (
              <div className="space-y-2 mb-3">
                {reviewedOverrides.map((item, idx) => (
                  <div
                    key={`ov-${idx}`}
                    className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-center bg-white p-2 rounded-lg border border-amber-100"
                  >
                    <div className="sm:col-span-4">
                      <DatePicker
                        size="small"
                        className="w-full"
                        format="DD/MM/YYYY"
                        placeholder="Ngày làm bù"
                        value={item.workDate ? dayjs(item.workDate) : null}
                        onChange={(d) => {
                          const str = d ? d.format('YYYY-MM-DD') : null;
                          setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, workDate: str } : row)));
                        }}
                      />
                    </div>
                    <div className="sm:col-span-7">
                      <Input
                        size="small"
                        value={item.reason}
                        placeholder="Lý do / Ghi chú ngày làm bù"
                        onChange={(e) => {
                          const val = e.target.value;
                          setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, reason: val } : row)));
                        }}
                      />
                    </div>
                    <div className="sm:col-span-1 flex justify-end">
                      <Button
                        size="small"
                        type="text"
                        danger
                        icon={<Trash2 size={14} />}
                        onClick={() => setReviewedOverrides((prev) => prev.filter((_, i) => i !== idx))}
                      />
                    </div>
                  </div>
                ))}
              </div>
            )}

            <div className="pt-2 border-t border-amber-100">
              <Checkbox checked={syncOverrides} onChange={(e) => setSyncOverrides(e.target.checked)}>
                <span className="font-semibold text-slate-800 text-xs">
                  Xác nhận đồng bộ danh sách trên vào bảng Lịch làm bù (working_day_overrides)
                </span>
              </Checkbox>
            </div>
          </div>

          {visibility === 'PRIVATE' && (
            <div className="p-3 bg-slate-50 border border-slate-200 rounded-md mb-4 space-y-3">
              <Form.Item
                name="requiredPermission"
                label="Quyền cần có để xem"
                rules={[{ required: true, message: 'Chọn quyền được phép xem chính sách này.' }]}
                className="!mb-2"
              >
                <Select
                  showSearch
                  optionFilterProp="label"
                  options={permissionOptions.map((option) => ({
                    value: option.code,
                    label: option.name,
                  }))}
                  placeholder="Chọn quyền để xem"
                />
              </Form.Item>
              <Form.Item
                name="departmentId"
                label="Giới hạn phòng ban (không bắt buộc)"
                className="!mb-0"
              >
                <Select
                  allowClear
                  showSearch
                  optionFilterProp="label"
                  options={departmentOptions.map((option) => ({
                    value: option.id,
                    label: option.name,
                  }))}
                  placeholder="Để trống nếu áp dụng cho mọi phòng ban có quyền"
                />
              </Form.Item>
            </div>
          )}

          <div className="grid gap-4 sm:grid-cols-3 items-center">
            <Form.Item name="effectiveFrom" label="Có hiệu lực từ" className="!mb-0">
              <DatePicker className="w-full" format="DD/MM/YYYY" placeholder="Chọn ngày" />
            </Form.Item>
            <Form.Item name="effectiveTo" label="Có hiệu lực đến" className="!mb-0">
              <DatePicker className="w-full" format="DD/MM/YYYY" placeholder="Không thời hạn" />
            </Form.Item>
            <Form.Item
              name="active"
              label="Trạng thái áp dụng"
              valuePropName="checked"
              className="!mb-0"
            >
              <Switch checkedChildren="Áp dụng" unCheckedChildren="Tạm ngừng" />
            </Form.Item>
          </div>
        </Form>
      </Modal>
    </div>
  );
};

export default EmployeePolicies;
