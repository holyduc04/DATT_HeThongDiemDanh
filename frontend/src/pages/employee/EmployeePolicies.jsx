import React, { useCallback, useEffect, useMemo, useState } from 'react';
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
  Steps,
  Switch,
  Table,
  Tag,
  TimePicker,
  Tooltip,
  Typography,
  Upload,
} from 'antd';
import dayjs from 'dayjs';
import { getErrorMessage } from '../../api/axiosClient';
import {
  ArrowLeft,
  ArrowRight,
  Download,
  FileCheck,
  FileText,
  Inbox,
  Megaphone,
  Plus,
  Search,
  Sliders,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { policyApi } from '../../api/policyApi';
import { branchApi } from '../../api/branchApi';
import { shiftApi } from '../../api/shiftApi';
import { useAuth } from '../../context/AuthContext';
import {
  ANNOUNCEMENT_CATEGORY_OPTIONS,
  getPolicyCategoryLabel,
  getPolicyDocumentTypeLabel,
  getPolicyVisibilityLabel,
  OVERTIME_DAY_TYPE_OPTIONS,
  OVERTIME_TIME_BAND_OPTIONS,
  POLICY_CATEGORY_OPTIONS,
} from '../../utils/displayLabels';

const minFloorForOtDayType = (dayType) => (dayType === 'HOLIDAY' ? 3.0 : dayType === 'REST_DAY' ? 2.0 : 1.5);

const DEFAULT_OVERRIDE_REASONS = {
  working: 'Đi làm bù theo thông báo',
  dayOff: 'Nghỉ hoán đổi theo thông báo',
};

const ANNOUNCEMENT_TEMPLATES = {
  LICH_NGHI_LE: {
    titlePlaceholder: 'VD: Thông báo Lịch nghỉ Lễ 30/04 - 01/05 năm 2026',
    summaryPlaceholder: 'Tóm tắt khoảng thời gian nghỉ lễ và lưu ý bàn giao công việc...',
    contentPlaceholder: 'Nêu rõ thời gian nghỉ lễ, đối tượng áp dụng, lịch trực (nếu có) và thời điểm đi làm trở lại...',
    effectiveFromLabel: 'Áp dụng từ ngày',
    effectiveToLabel: 'Hết hiệu lực ngày',
    helperNote: 'Thông báo này có thể đồng bộ trực tiếp vào Lịch nghỉ Lễ / Tết toàn công ty (miễn chấm công & áp dụng hệ số OT ngày lễ) và cập nhật cho Chatbot.',
  },
  DOI_LICH_LAM: {
    titlePlaceholder: 'VD: Thông báo Đổi lịch làm bù Thứ 7 cho dịp nghỉ lễ 30/04',
    summaryPlaceholder: 'Tóm tắt ngày nghỉ hoán đổi và ngày đi làm bù tương ứng...',
    contentPlaceholder: 'Nêu rõ ngày nghỉ hoán đổi, ngày đi làm bù, khung giờ làm việc và bộ phận áp dụng...',
    effectiveFromLabel: 'Áp dụng từ ngày',
    effectiveToLabel: 'Hết hiệu lực ngày',
    helperNote: 'Thông báo này có thể đồng bộ trực tiếp vào bảng Ngày làm bù / Nghỉ hoán đổi (tác động lịch làm việc & bảng công) và cập nhật cho Chatbot.',
  },
  NHAN_SU_TO_CHUC: {
    titlePlaceholder: 'VD: Thông báo bổ nhiệm Trưởng phòng / Điều chỉnh cơ cấu tổ chức',
    summaryPlaceholder: 'Tóm tắt quyết định nhân sự hoặc thay đổi tổ chức...',
    contentPlaceholder: 'Nêu rõ nội dung bổ nhiệm, điều chuyển, thay đổi đầu mối phụ trách và thời điểm hiệu lực...',
    effectiveFromLabel: 'Bắt đầu hiển thị từ',
    effectiveToLabel: 'Hiển thị đến ngày',
    helperNote: 'Thông báo chỉ phục vụ công bố tới nhân viên và tra cứu qua Chatbot, không làm thay đổi lịch chấm công hay bảng lương.',
  },
  SU_KIEN_NOI_BO: {
    titlePlaceholder: 'VD: Thông báo chương trình Team Building / Khám sức khỏe định kỳ',
    summaryPlaceholder: 'Tóm tắt thời gian, địa điểm và đối tượng tham gia sự kiện...',
    contentPlaceholder: 'Nêu rõ lịch trình, địa điểm, hướng dẫn đăng ký và đầu mối liên hệ của sự kiện...',
    effectiveFromLabel: 'Bắt đầu hiển thị từ',
    effectiveToLabel: 'Kết thúc hiển thị ngày',
    helperNote: 'Thông báo chỉ phục vụ công bố tới nhân viên và tra cứu qua Chatbot, không làm thay đổi lịch chấm công hay bảng lương.',
  },
  THONG_BAO_CHUNG: {
    titlePlaceholder: 'VD: Thông báo lịch bảo trì hệ thống / Lưu ý vận hành nội bộ',
    summaryPlaceholder: 'Tóm tắt ngắn gọn nội dung thông báo để hiển thị trên danh sách...',
    contentPlaceholder: 'Nhập hoặc dán nội dung chi tiết thông báo tại đây, hoặc tải tệp PDF/Word ở trên để tự động điền...',
    effectiveFromLabel: 'Bắt đầu hiển thị từ',
    effectiveToLabel: 'Hiển thị đến ngày',
    helperNote: 'Thông báo chỉ phục vụ công bố tới nhân viên và tra cứu qua Chatbot, không làm thay đổi lịch chấm công hay bảng lương.',
  },
};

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
  const [modalDocType, setModalDocType] = useState('POLICY');
  const [modalOpen, setModalOpen] = useState(false);
  const [searchText, setSearchText] = useState('');
  const [docTypeFilter, setDocTypeFilter] = useState('ALL');
  const [categoryFilter, setCategoryFilter] = useState(null);
  const [attachment, setAttachment] = useState(null);
  const [liveParameters, setLiveParameters] = useState(null);
  const [reviewedHolidays, setReviewedHolidays] = useState([]);
  const [reviewedOverrides, setReviewedOverrides] = useState([]);
  const [reviewedOvertimeRates, setReviewedOvertimeRates] = useState([]);
  const [syncHolidays, setSyncHolidays] = useState(false);
  const [syncOverrides, setSyncOverrides] = useState(false);
  const [syncOvertimeRates, setSyncOvertimeRates] = useState(false);
  const [extractingText, setExtractingText] = useState(false);
  const [schedulePreview, setSchedulePreview] = useState(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [hasAnalyzedContent, setHasAnalyzedContent] = useState(false);
  const [pendingReviewPrompt, setPendingReviewPrompt] = useState(false);
  const [announcementStep, setAnnouncementStep] = useState(0);
  const [extractionWarnings, setExtractionWarnings] = useState([]);
  const [expandedOverrideRows, setExpandedOverrideRows] = useState({});
  const [branches, setBranches] = useState([]);
  const [shifts, setShifts] = useState([]);

  const visibility = Form.useWatch('visibility', form);
  const selectedCategory = Form.useWatch('category', form);
  const selectedDepartmentId = Form.useWatch('departmentId', form);
  const watchSyncOperational = Form.useWatch('syncOperationalParameters', form);
  const canManage = hasPermission('policy:manage');
  const isAnnouncementModal = modalDocType === 'ANNOUNCEMENT';
  const activeAnnouncementTemplate = ANNOUNCEMENT_TEMPLATES[selectedCategory] || ANNOUNCEMENT_TEMPLATES.THONG_BAO_CHUNG;

  const loadPolicies = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [data, liveParams] = await Promise.all([
        policyApi.list(),
        policyApi.getLiveParameters().catch(() => null),
      ]);
      setPolicies(Array.isArray(data) ? data : []);
      setLiveParameters(liveParams || null);
    } catch {
      setPolicies([]);
      setError('Không tải được danh sách quy chế và thông báo trong phạm vi tài khoản được xem.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadPolicies();
  }, [loadPolicies]);

  const openManagement = async () => {
    try {
      const [permissions, departments, branchList, shiftList] = await Promise.all([
        policyApi.getPermissionOptions(),
        policyApi.getDepartmentOptions(),
        branchApi.getAllBranches(true).catch(() => []),
        shiftApi.getAllShifts().catch(() => []),
      ]);
      setPermissionOptions(permissions || []);
      setDepartmentOptions(departments || []);
      setBranches(Array.isArray(branchList) ? branchList : []);
      setShifts(Array.isArray(shiftList) ? shiftList : []);
    } catch (err) {
      message.error(getErrorMessage(err, 'Không tải được danh mục phạm vi phân quyền.'));
    }
  };

  const openCreate = (docType = 'POLICY') => {
    setEditing(null);
    setModalDocType(docType);
    setAttachment(null);
    setReviewedHolidays([]);
    setReviewedOverrides([]);
    setReviewedOvertimeRates([]);
    setSyncHolidays(false);
    setSyncOverrides(false);
    setSyncOvertimeRates(false);
    setSchedulePreview(null);
    setExtractionWarnings([]);
    setHasAnalyzedContent(false);
    setPendingReviewPrompt(false);
    setAnnouncementStep(0);
    form.resetFields();
    form.setFieldsValue({
      documentType: docType,
      visibility: 'PUBLIC',
      active: true,
      category: docType === 'ANNOUNCEMENT' ? 'THONG_BAO_CHUNG' : 'CHẤM CÔNG',
      replacesPolicyId: null,
      syncOperationalParameters: false,
      gracePeriodMinutes: liveParameters?.gracePeriodMinutes ?? null,
      standardWorkHours: liveParameters?.standardWorkHoursPerDay ?? null,
    });
    setModalOpen(true);
    openManagement();
  };

  const openEdit = (policy) => {
    const docType = policy.documentType === 'ANNOUNCEMENT' ? 'ANNOUNCEMENT' : 'POLICY';
    setEditing(policy);
    setModalDocType(docType);
    const existingHolidays = Array.isArray(policy.holidays) ? policy.holidays.map((h) => ({
      holidayName: h.holidayName || policy.title || '',
      startDate: h.startDate || null,
      endDate: h.endDate || h.startDate || null,
      payMultiplier: h.payMultiplier ?? 3.0,
    })) : [];
    const existingOverrides = Array.isArray(policy.workingDayOverrides) ? policy.workingDayOverrides.map((o) => ({
      workDate: o.workDate || null,
      endDate: o.endDate || o.workDate || null,
      isWorkingDay: o.isWorkingDay !== false,
      reason: o.reason || '',
      branchId: o.branchId ?? null,
      departmentId: o.departmentId ?? null,
      shiftId: o.shiftId ?? null,
      overrideStartTime: o.overrideStartTime ? String(o.overrideStartTime).slice(0, 5) : null,
      overrideEndTime: o.overrideEndTime ? String(o.overrideEndTime).slice(0, 5) : null,
      countsInNominalWorkdays: o.countsInNominalWorkdays ?? (o.isWorkingDay !== false),
      excusePayRate: o.excusePayRate != null ? Number(o.excusePayRate) : 1.0,
      exemptAnnualLeave: o.exemptAnnualLeave ?? (o.isWorkingDay === false),
      otDayType: o.otDayType || (o.isWorkingDay !== false ? 'WORKDAY' : 'REST_DAY'),
      waiveLate: Boolean(o.waiveLate),
      waiveEarlyLeave: Boolean(o.waiveEarlyLeave),
      allowRemoteWithoutGps: Boolean(o.allowRemoteWithoutGps),
      scopeWarning: o.scopeWarning || null,
      sourceSnippet: o.sourceSnippet || null,
    })) : [];
    const existingOvertimeRates = Array.isArray(policy.overtimeRatePolicies)
      ? policy.overtimeRatePolicies.map((o) => ({
          dayType: o.dayType || 'WORKDAY',
          timeBand: o.timeBand || 'DAY',
          multiplier: o.multiplier ?? minFloorForOtDayType(o.dayType),
        }))
      : [];
    setReviewedHolidays(existingHolidays);
    setReviewedOverrides(existingOverrides);
    setReviewedOvertimeRates(existingOvertimeRates);
    setSyncHolidays(existingHolidays.length > 0);
    setSyncOverrides(existingOverrides.length > 0);
    setSyncOvertimeRates(existingOvertimeRates.length > 0);
    setSchedulePreview(null);
    setExtractionWarnings([]);
    setHasAnalyzedContent(existingHolidays.length > 0 || existingOverrides.length > 0);
    setPendingReviewPrompt(false);
    setAnnouncementStep(0);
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
      documentType: docType,
      active: policy.active,
      replacesPolicyId: null,
      syncOperationalParameters: false,
      gracePeriodMinutes: policy.gracePeriodMinutes ?? liveParameters?.gracePeriodMinutes ?? null,
      standardWorkHours: policy.standardWorkHours ?? liveParameters?.standardWorkHoursPerDay ?? null,
      effectiveFrom: policy.effectiveFrom ? dayjs(policy.effectiveFrom) : null,
      effectiveTo: policy.effectiveTo ? dayjs(policy.effectiveTo) : null,
    });
    setModalOpen(true);
    openManagement();
  };

  useEffect(() => {
    if (!modalOpen || !isAnnouncementModal) {
      setSchedulePreview(null);
      return;
    }
    const validHolidays = syncHolidays
      ? reviewedHolidays.filter((h) => h.startDate).map((h) => ({
          holidayName: h.holidayName || form.getFieldValue('title') || 'Nghỉ lễ theo thông báo',
          startDate: h.startDate,
          endDate: h.endDate || h.startDate,
          payMultiplier: h.payMultiplier != null ? Number(h.payMultiplier) : 3.0,
        }))
      : [];
    const validOverrides = syncOverrides
      ? reviewedOverrides.map((o) => ({
          workDate: o.workDate || null,
          endDate: o.endDate || o.workDate || null,
          isWorkingDay: o.isWorkingDay !== false,
          reason: o.reason || (o.isWorkingDay !== false ? DEFAULT_OVERRIDE_REASONS.working : DEFAULT_OVERRIDE_REASONS.dayOff),
          branchId: o.branchId ?? null,
          departmentId: o.departmentId ?? null,
          shiftId: o.shiftId ?? null,
          overrideStartTime: o.overrideStartTime ? `${String(o.overrideStartTime).slice(0, 5)}:00` : null,
          overrideEndTime: o.overrideEndTime ? `${String(o.overrideEndTime).slice(0, 5)}:00` : null,
          countsInNominalWorkdays: o.countsInNominalWorkdays ?? (o.isWorkingDay !== false),
          excusePayRate: o.excusePayRate != null ? Number(o.excusePayRate) : 1.0,
          exemptAnnualLeave: o.exemptAnnualLeave ?? (o.isWorkingDay === false),
          otDayType: o.otDayType || (o.isWorkingDay !== false ? 'WORKDAY' : 'REST_DAY'),
          waiveLate: Boolean(o.waiveLate),
          waiveEarlyLeave: Boolean(o.waiveEarlyLeave),
          allowRemoteWithoutGps: Boolean(o.allowRemoteWithoutGps),
        }))
      : [];

    if (!syncHolidays && !syncOverrides) {
      setSchedulePreview(null);
      return;
    }

    let cancelled = false;
    const timer = setTimeout(async () => {
      setPreviewLoading(true);
      try {
        const res = await policyApi.previewScheduleSync({
          policyId: editing?.id || null,
          visibility: visibility || 'PUBLIC',
          departmentId: visibility === 'PRIVATE' ? selectedDepartmentId || null : null,
          syncHolidays: Boolean(syncHolidays),
          holidays: validHolidays,
          syncWorkingDayOverrides: Boolean(syncOverrides),
          workingDayOverrides: validOverrides,
        });
        if (!cancelled) setSchedulePreview(res || null);
      } catch {
        if (!cancelled) setSchedulePreview(null);
      } finally {
        if (!cancelled) setPreviewLoading(false);
      }
    }, 250);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [
    modalOpen,
    isAnnouncementModal,
    editing?.id,
    visibility,
    selectedDepartmentId,
    syncHolidays,
    syncOverrides,
    reviewedHolidays,
    reviewedOverrides,
    form,
  ]);

  const mergeExtractedSchedule = (res, fallbackTitle) => {
    let addedCount = 0;
    if (Array.isArray(res?.suggestedHolidays) && res.suggestedHolidays.length > 0) {
      setReviewedHolidays((prev) => {
        const seen = new Set(prev.map((h) => `${h.startDate || ''}..${h.endDate || h.startDate || ''}`));
        const next = [...prev];
        for (const h of res.suggestedHolidays) {
          if (!h?.startDate) continue;
          const end = h.endDate || h.startDate;
          const key = `${h.startDate}..${end}`;
          if (!seen.has(key)) {
            seen.add(key);
            next.push({
              holidayName: h.holidayName || fallbackTitle || 'Nghỉ lễ theo thông báo',
              startDate: h.startDate,
              endDate: end,
              payMultiplier: h.payMultiplier ?? 3.0,
              sourceSnippet: h.sourceSnippet || null,
            });
            addedCount += 1;
          }
        }
        return next;
      });
      setSyncHolidays(true);
    }
    if (Array.isArray(res?.warnings) && res.warnings.length > 0) {
      setExtractionWarnings((prev) => Array.from(new Set([...prev, ...res.warnings.filter(Boolean)])));
    }
    if (Array.isArray(res?.suggestedWorkingDayOverrides) && res.suggestedWorkingDayOverrides.length > 0) {
      setReviewedOverrides((prev) => {
        const seen = new Set(prev.map((o) => `${o.workDate || ''}|${o.endDate || ''}|${o.branchId ?? ''}|${o.departmentId ?? ''}|${o.shiftId ?? ''}|${o.reason || ''}`));
        const next = [...prev];
        for (const o of res.suggestedWorkingDayOverrides) {
          if (!o) continue;
          const isWorking = o.isWorkingDay !== false;
          const reason = o.reason || (isWorking ? DEFAULT_OVERRIDE_REASONS.working : DEFAULT_OVERRIDE_REASONS.dayOff);
          const key = `${o.workDate || ''}|${o.endDate || o.workDate || ''}|${o.branchId ?? ''}|${o.departmentId ?? ''}|${o.shiftId ?? ''}|${reason}`;
          if (seen.has(key)) continue;
          seen.add(key);
          next.push({
            workDate: o.workDate || null,
            endDate: o.endDate || o.workDate || null,
            isWorkingDay: isWorking,
            reason,
            sourceSnippet: o.sourceSnippet || null,
            branchId: o.branchId ?? null,
            departmentId: o.departmentId ?? null,
            shiftId: o.shiftId ?? null,
            overrideStartTime: o.overrideStartTime ? String(o.overrideStartTime).slice(0, 5) : null,
            overrideEndTime: o.overrideEndTime ? String(o.overrideEndTime).slice(0, 5) : null,
            countsInNominalWorkdays: o.countsInNominalWorkdays ?? isWorking,
            excusePayRate: o.excusePayRate != null ? Number(o.excusePayRate) : 1.0,
            exemptAnnualLeave: o.exemptAnnualLeave ?? !isWorking,
            otDayType: o.otDayType || (isWorking ? 'WORKDAY' : 'REST_DAY'),
            waiveLate: Boolean(o.waiveLate),
            waiveEarlyLeave: Boolean(o.waiveEarlyLeave),
            allowRemoteWithoutGps: Boolean(o.allowRemoteWithoutGps),
            scopeWarning: o.scopeWarning || null,
          });
          addedCount += 1;
        }
        return next;
      });
      setSyncOverrides(true);
    }
    return addedCount;
  };

  const handleAnalyzeAnnouncementText = async (silentIfEmpty = false) => {
    const values = form.getFieldsValue();
    const content = (values.content || '').trim();
    const title = (values.title || '').trim();
    if (!content) {
      if (!silentIfEmpty) {
        message.warning('Vui lòng nhập nội dung thông báo trước khi phân tích.');
      }
      return { foundAny: false, aiExtracted: false };
    }
    setExtractingText(true);
    try {
      const res = await policyApi.extractParameters({
        title: title || undefined,
        text: content,
        effectiveFrom: values.effectiveFrom?.format('YYYY-MM-DD') || undefined,
      });
      setHasAnalyzedContent(true);
      const totalSuggested =
        (Array.isArray(res?.suggestedHolidays) ? res.suggestedHolidays.length : 0)
        + (Array.isArray(res?.suggestedWorkingDayOverrides) ? res.suggestedWorkingDayOverrides.length : 0);
      mergeExtractedSchedule(res, title);
      if (totalSuggested > 0) {
        if (!silentIfEmpty) {
          message.success(`AI đã gợi ý ${totalSuggested} mục lịch bên dưới — vui lòng kiểm tra, chỉnh sửa rồi xác nhận Lưu.`);
        }
        return { foundAny: true, aiExtracted: Boolean(res?.aiExtracted) };
      }
      if (!silentIfEmpty) {
        if (res?.aiExtracted === false) {
          message.info('Dịch vụ AI phân tích hiện chưa khả dụng — bạn có thể bấm các nút "+ Thêm" bên dưới để nhập tay.');
        } else {
          message.info('Không phát hiện ngày nghỉ lễ hoặc đổi lịch làm cụ thể trong nội dung. Bạn vẫn có thể thêm tay nếu cần.');
        }
      }
      return { foundAny: false, aiExtracted: Boolean(res?.aiExtracted) };
    } catch (err) {
      if (!silentIfEmpty) {
        message.error(getErrorMessage(err, 'Không thể phân tích nội dung thông báo. Bạn có thể thêm lịch bằng tay bên dưới.'));
      }
      return { foundAny: false, aiExtracted: false };
    } finally {
      setExtractingText(false);
    }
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

      const currentValues = form.getFieldsValue();
      if (!currentValues.title) {
        const cleanName = res.fileName.replace(/\.[^/.]+$/, '').replace(/[_-]/g, ' ');
        form.setFieldValue('title', cleanName);
      }
      if (res.extractedText) {
        form.setFieldValue('content', res.extractedText);
        if (!currentValues.summary) {
          const firstPara = res.extractedText.slice(0, 200).replace(/\s+/g, ' ').trim();
          form.setFieldValue('summary', firstPara ? `${firstPara}...` : '');
        }
      }

      if (isAnnouncementModal) {
        setHasAnalyzedContent(true);
        mergeExtractedSchedule(res, form.getFieldValue('title'));
      } else if (Array.isArray(res.suggestedOvertimeRatePolicies) && res.suggestedOvertimeRatePolicies.length > 0) {
        setReviewedOvertimeRates(res.suggestedOvertimeRatePolicies.map((o) => ({
          dayType: o.dayType || 'WORKDAY',
          timeBand: o.timeBand || 'DAY',
          multiplier: o.multiplier ?? minFloorForOtDayType(o.dayType),
        })));
        setSyncOvertimeRates(true);
      }
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể trích xuất tệp tài liệu.'));
    } finally {
      setUploadingDoc(false);
    }
    return false;
  };

  const handleRemoveAttachment = () => {
    setAttachment(null);
  };

  const handleNextAnnouncementStep = async () => {
    try {
      await form.validateFields();
    } catch {
      return;
    }
    const shouldAutoAnalyze = !hasAnalyzedContent
      && reviewedHolidays.length === 0
      && reviewedOverrides.length === 0;
    if (shouldAutoAnalyze) {
      await handleAnalyzeAnnouncementText(true);
    }
    setPendingReviewPrompt(false);
    setAnnouncementStep(1);
  };

  const handleSaveTextOnly = async () => {
    try {
      const values = await form.validateFields();
      await save(values, { skipScheduleSync: true });
    } catch {
      // Validation errors already shown on form
    }
  };

  const save = async (values, options = {}) => {
    const skipScheduleSync = Boolean(options?.skipScheduleSync);

    setSaving(true);
    try {
      const isPolicyAttendance = !isAnnouncementModal && values.category === 'CHẤM CÔNG';
      const isPolicyOt = !isAnnouncementModal && values.category === 'LÀM THÊM GIỜ (OT)';
      const effectiveSyncHolidays = !skipScheduleSync && isAnnouncementModal && Boolean(syncHolidays);
      const effectiveSyncOverrides = !skipScheduleSync && isAnnouncementModal && Boolean(syncOverrides);
      if (effectiveSyncOverrides && reviewedOverrides.some((o) => !o.workDate)) {
        message.error('Vui lòng chọn ngày áp dụng cho tất cả quy tắc điều chỉnh lịch trước khi lưu.');
        setSaving(false);
        return;
      }

      const payload = {
        ...values,
        documentType: modalDocType,
        replacesPolicyId: !editing && !isAnnouncementModal && values.replacesPolicyId
          ? Number(values.replacesPolicyId)
          : null,
        syncOperationalParameters: isPolicyAttendance && Boolean(values.syncOperationalParameters),
        gracePeriodMinutes: isPolicyAttendance && values.gracePeriodMinutes != null ? Number(values.gracePeriodMinutes) : null,
        standardWorkHours: isPolicyAttendance && values.standardWorkHours != null ? Number(values.standardWorkHours) : null,
        penaltyAmount: null,
        otRateNormal: null,
        attachmentUrl: attachment?.url || null,
        attachmentName: attachment?.name || null,
        fileType: attachment?.type || null,
        effectiveFrom: values.effectiveFrom?.format('YYYY-MM-DD') || null,
        effectiveTo: values.effectiveTo?.format('YYYY-MM-DD') || null,
        requiredPermission: values.visibility === 'PRIVATE' ? values.requiredPermission : null,
        departmentId: values.visibility === 'PRIVATE' ? values.departmentId || null : null,
        syncHolidays: effectiveSyncHolidays,
        holidays: effectiveSyncHolidays
          ? reviewedHolidays
              .filter((h) => h.startDate)
              .map((h) => ({
                holidayName: h.holidayName || values.title,
                startDate: h.startDate,
                endDate: h.endDate || h.startDate,
                payMultiplier: h.payMultiplier != null ? Number(h.payMultiplier) : 3.0,
              }))
          : [],
        syncWorkingDayOverrides: effectiveSyncOverrides,
        workingDayOverrides: effectiveSyncOverrides
          ? reviewedOverrides.map((o) => ({
              workDate: o.workDate,
              endDate: o.endDate || o.workDate,
              isWorkingDay: o.isWorkingDay !== false,
              reason: o.reason || `Đổi lịch làm từ ${values.title}`,
              branchId: o.branchId ?? null,
              departmentId: o.departmentId ?? null,
              shiftId: o.shiftId ?? null,
              overrideStartTime: o.isWorkingDay !== false && o.overrideStartTime ? `${String(o.overrideStartTime).slice(0, 5)}:00` : null,
              overrideEndTime: o.isWorkingDay !== false && o.overrideEndTime ? `${String(o.overrideEndTime).slice(0, 5)}:00` : null,
              countsInNominalWorkdays: o.countsInNominalWorkdays ?? (o.isWorkingDay !== false),
              excusePayRate: o.excusePayRate != null ? Number(o.excusePayRate) : 1.0,
              exemptAnnualLeave: o.exemptAnnualLeave ?? (o.isWorkingDay === false),
              otDayType: o.otDayType || (o.isWorkingDay !== false ? 'WORKDAY' : 'REST_DAY'),
              waiveLate: o.isWorkingDay !== false && Boolean(o.waiveLate),
              waiveEarlyLeave: o.isWorkingDay !== false && Boolean(o.waiveEarlyLeave),
              allowRemoteWithoutGps: o.isWorkingDay !== false && Boolean(o.allowRemoteWithoutGps),
            }))
          : [],
        syncRoleCompensationPolicies: false,
        roleCompensationPolicies: [],
        syncOvertimeRatePolicies: isPolicyOt && Boolean(syncOvertimeRates),
        overtimeRatePolicies: isPolicyOt && syncOvertimeRates
          ? reviewedOvertimeRates
              .filter((o) => o.dayType && o.timeBand && o.multiplier != null)
              .map((o) => ({
                dayType: o.dayType,
                timeBand: o.timeBand,
                multiplier: Number(o.multiplier),
              }))
          : [],
      };

      const savedResp = editing
        ? await policyApi.update(editing.id, payload)
        : await policyApi.create(payload);

      const label = isAnnouncementModal ? 'thông báo' : 'quy chế';
      const syncInfo = savedResp?.syncSummary;
      const syncParts = [];
      if (syncInfo) {
        if (syncInfo.holidayRangesSynced > 0) syncParts.push(`${syncInfo.holidayRangesSynced} kỳ nghỉ lễ`);
        if (syncInfo.compensatoryOffCount > 0) syncParts.push(`${syncInfo.compensatoryOffCount} ngày nghỉ hoán đổi`);
        if (syncInfo.compensatoryWorkdayCount > 0) syncParts.push(`${syncInfo.compensatoryWorkdayCount} ngày đi làm bù`);
        if (syncInfo.autoShiftsRemoved > 0) syncParts.push(`dọn ${syncInfo.autoShiftsRemoved} ca mặc định`);
        if (syncInfo.autoShiftsCreated > 0) syncParts.push(`bù ${syncInfo.autoShiftsCreated} ca làm việc`);
        if (syncInfo.leaveDaysExempted > 0) syncParts.push(`hoàn ${syncInfo.leaveDaysExempted} ngày phép`);
      }
      const syncSuffix = syncParts.length > 0 ? ` Đồng bộ: ${syncParts.join(', ')}.` : '';
      message.success(
        (editing ? `Đã cập nhật ${label}.` : `Đã tạo ${label} và lập chỉ mục cho Chatbot.`) + syncSuffix
      );
      setPendingReviewPrompt(false);
      setModalOpen(false);
      await loadPolicies();
    } catch (saveError) {
      message.error(getErrorMessage(saveError, 'Không lưu được văn bản.'));
    } finally {
      setSaving(false);
    }
  };

  const deactivate = async (id) => {
    try {
      await policyApi.deactivate(id);
      message.success('Đã ngừng áp dụng văn bản.');
      await loadPolicies();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không ngừng áp dụng được văn bản.'));
    }
  };

  const docTypeCounts = useMemo(() => ({
    ALL: policies.length,
    POLICY: policies.filter((p) => (p.documentType || 'POLICY') !== 'ANNOUNCEMENT').length,
    ANNOUNCEMENT: policies.filter((p) => p.documentType === 'ANNOUNCEMENT').length,
  }), [policies]);

  const allCategoryFilterOptions = useMemo(() => {
    const map = new Map();
    [...POLICY_CATEGORY_OPTIONS, ...ANNOUNCEMENT_CATEGORY_OPTIONS].forEach((opt) => map.set(opt.value, opt.label));
    policies.forEach((p) => {
      if (p.category && !map.has(p.category)) {
        map.set(p.category, getPolicyCategoryLabel(p.category));
      }
    });
    return [...map.entries()].map(([value, label]) => ({ value, label }));
  }, [policies]);

  const filteredPolicies = useMemo(() => policies.filter((p) => {
    const normalizedType = p.documentType === 'ANNOUNCEMENT' ? 'ANNOUNCEMENT' : 'POLICY';
    if (docTypeFilter !== 'ALL' && normalizedType !== docTypeFilter) return false;
    if (categoryFilter && p.category !== categoryFilter) return false;
    if (!searchText) return true;
    const query = searchText.toLowerCase();
    return (
      p.title?.toLowerCase().includes(query) ||
      p.category?.toLowerCase().includes(query) ||
      getPolicyCategoryLabel(p.category).toLowerCase().includes(query) ||
      p.summary?.toLowerCase().includes(query)
    );
  }), [policies, docTypeFilter, categoryFilter, searchText]);

  const hasOtLiveRates = liveParameters
    && (liveParameters.otWeekdayRate != null || liveParameters.otWeekendRate != null || liveParameters.otHolidayRate != null);

  const columns = [
    {
      title: 'Tên văn bản & Phân loại',
      key: 'title',
      width: 300,
      render: (_, policy) => {
        const isAnn = policy.documentType === 'ANNOUNCEMENT';
        return (
          <div className="space-y-1">
            <Text strong className="text-slate-800 text-sm block">
              {policy.title}
            </Text>
            <div className="flex flex-wrap items-center gap-1.5">
              <Tag color={isAnn ? 'orange' : 'geekblue'} className="text-xs font-medium mr-0">
                {isAnn ? 'Thông báo' : 'Quy chế'}
              </Tag>
              <Tag color="blue" className="text-xs font-normal mr-0">
                {getPolicyCategoryLabel(policy.category)}
              </Tag>
              {policy.active ? (
                <Tag color="success" className="text-xs font-normal mr-0">
                  Áp dụng
                </Tag>
              ) : (
                <Tag color="default" className="text-xs font-normal mr-0">
                  Tạm ngừng
                </Tag>
              )}
            </div>
          </div>
        );
      },
    },
    {
      title: 'Tóm tắt nội dung',
      dataIndex: 'summary',
      key: 'summary',
      width: 310,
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
      width: 190,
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
              <Space direction="horizontal" size="small">
                <Button size="small" onClick={() => openEdit(policy)}>
                  Sửa
                </Button>
                <Popconfirm
                  title="Ngừng áp dụng văn bản này?"
                  description="AI Chatbot sẽ không trích dẫn văn bản này nữa; dữ liệu công/lương lịch sử vẫn được giữ nguyên."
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
    <div className="mx-auto max-w-7xl space-y-4 p-4 sm:p-6">
      {/* Header bar */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <Title level={3} className="!mb-1">
            Quy chế &amp; Thông báo
          </Title>
          <Text type="secondary" className="text-xs sm:text-sm">
            Công bố nội quy, văn bản quy chế, thông báo nội bộ và phục vụ tra cứu qua AI Chatbot.
          </Text>
        </div>
        {canManage && (
          <div className="flex shrink-0 flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => openCreate('POLICY')}
              className="inline-flex items-center gap-1.5 rounded-lg bg-slate-800 px-3.5 py-2 text-xs font-medium text-white transition hover:bg-slate-700"
            >
              <Plus size={15} />
              <span>Tạo Quy chế</span>
            </button>
            <button
              type="button"
              onClick={() => openCreate('ANNOUNCEMENT')}
              className="inline-flex items-center gap-1.5 rounded-lg border border-amber-300 bg-amber-50 px-3.5 py-2 text-xs font-medium text-amber-800 transition hover:bg-amber-100"
            >
              <Megaphone size={15} />
              <span>Tạo Thông báo</span>
            </button>
          </div>
        )}
      </div>

      {/* Live parameters strip */}
      {liveParameters && (
        <div className="rounded-2xl border border-slate-200/90 bg-[#f8fafc] px-4 py-3 shadow-xs">
          <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-slate-600">
            <span className="font-semibold text-slate-800">Thông số đang áp dụng hiện tại:</span>
            <span>
              Ân hạn đi muộn:{' '}
              <strong className="tabular-nums text-slate-800">
                {liveParameters.gracePeriodMinutes != null ? `${liveParameters.gracePeriodMinutes} phút` : '—'}
              </strong>
            </span>
            <span className="text-slate-300">·</span>
            <span>
              Giờ chuẩn:{' '}
              <strong className="tabular-nums text-slate-800">
                {liveParameters.standardWorkHoursPerDay != null ? `${liveParameters.standardWorkHoursPerDay} giờ/ngày` : '—'}
              </strong>
            </span>
            {hasOtLiveRates && (
              <>
                <span className="text-slate-300">·</span>
                <span>
                  Hệ số OT:{' '}
                  <strong className="tabular-nums text-slate-800">
                    Ngày thường x{liveParameters.otWeekdayRate ?? 1.5}
                    {liveParameters.otWeekendRate != null ? ` / Cuối tuần x${liveParameters.otWeekendRate}` : ''}
                    {liveParameters.otHolidayRate != null ? ` / Lễ x${liveParameters.otHolidayRate}` : ''}
                  </strong>
                </span>
              </>
            )}
            <span className="text-slate-300">·</span>
            <span>
              Tạm ứng tháng{' '}
              {liveParameters.month && liveParameters.year
                ? `${String(liveParameters.month).padStart(2, '0')}/${liveParameters.year}`
                : dayjs().format('MM/YYYY')}
              :{' '}
              {liveParameters.advanceMaxPerRequest != null ? (
                <strong className="tabular-nums text-slate-800">
                  {Number(liveParameters.advanceMaxPerRequest).toLocaleString('vi-VN')} đ/đơn, tối đa{' '}
                  {Number(liveParameters.advanceMaxPerMonth || 0).toLocaleString('vi-VN')} đ/tháng
                </strong>
              ) : (
                <span className="italic text-slate-500">Chưa ban hành</span>
              )}
            </span>
          </div>
        </div>
      )}

      {/* Filter toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Lọc theo loại văn bản">
          {[
            { key: 'ALL', label: 'Tất cả', count: docTypeCounts.ALL, active: 'border-slate-800 bg-slate-800 text-white' },
            { key: 'POLICY', label: getPolicyDocumentTypeLabel('POLICY'), count: docTypeCounts.POLICY, active: 'border-indigo-500 bg-indigo-50 text-indigo-700' },
            { key: 'ANNOUNCEMENT', label: getPolicyDocumentTypeLabel('ANNOUNCEMENT'), count: docTypeCounts.ANNOUNCEMENT, active: 'border-amber-500 bg-amber-50 text-amber-800' },
          ].map((pill) => {
            const selected = docTypeFilter === pill.key;
            return (
              <button
                key={pill.key}
                type="button"
                onClick={() => setDocTypeFilter(pill.key)}
                className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-medium transition ${
                  selected ? pill.active : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50'
                }`}
              >
                <span>{pill.label}</span>
                <span className={`rounded-full px-1.5 py-0.5 text-[11px] tabular-nums ${
                  selected ? 'bg-black/10' : 'bg-slate-100 text-slate-600'
                }`}>{pill.count}</span>
              </button>
            );
          })}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Select
            allowClear
            placeholder="Tất cả chủ đề"
            value={categoryFilter}
            onChange={(val) => setCategoryFilter(val ?? null)}
            options={allCategoryFilterOptions}
            className="w-56"
            aria-label="Lọc theo chủ đề"
          />
          <div className="w-64">
            <Input
              placeholder="Tìm theo tên hoặc nội dung..."
              prefix={<Search size={15} className="text-slate-400" />}
              value={searchText}
              onChange={(e) => setSearchText(e.target.value)}
              allowClear
            />
          </div>
        </div>
      </div>

      {error && <Alert type="error" showIcon message={error} />}

      {/* Main Table Card */}
      <Card className="shadow-sm border-slate-200" styles={{ body: { padding: 0 } }}>
        {policies.length === 0 && !loading ? (
          <div className="py-12">
            <Empty
              image={<FileText size={48} className="mx-auto text-slate-300" />}
              description="Chưa có quy chế hoặc thông báo nào khả dụng"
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
              showTotal: (total) => `Tổng cộng ${total} văn bản`,
            }}
            expandable={{
              expandedRowRender: (policy) => (
                <div className="bg-slate-50 p-4 rounded-md border border-slate-200 space-y-3">
                  <div className="flex items-center justify-between border-b pb-2 border-slate-200">
                    <Text strong className="text-slate-700">
                      Nội dung chi tiết:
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

      {/* Create / Edit Modal */}
      <Modal
        title={
          isAnnouncementModal
            ? (editing ? 'Cập nhật Thông báo' : 'Tạo Thông báo mới')
            : (editing ? 'Cập nhật Quy chế & Nội quy' : 'Tạo Quy chế & Nội quy mới')
        }
        open={modalOpen}
        onCancel={() => setModalOpen(false)}
        onOk={!isAnnouncementModal ? () => form.submit() : undefined}
        confirmLoading={saving}
        okText="Lưu & Áp dụng quy chế"
        cancelText="Hủy"
        destroyOnHidden
        centered
        width={isAnnouncementModal ? 840 : 760}
        styles={{ body: { maxHeight: '72vh', overflowY: 'auto', paddingRight: 6 } }}
        footer={
          isAnnouncementModal
            ? (
                <div className="flex flex-wrap items-center justify-between gap-2 pt-2">
                  <div>
                    {announcementStep === 1 ? (
                      <Button
                        icon={<ArrowLeft size={14} />}
                        onClick={() => setAnnouncementStep(0)}
                        disabled={saving}
                      >
                        Quay lại sửa nội dung
                      </Button>
                    ) : (
                      <Button onClick={() => setModalOpen(false)} disabled={saving || extractingText}>
                        Hủy
                      </Button>
                    )}
                  </div>
                  <Space wrap>
                    {announcementStep === 0 ? (
                      <>
                        <Button
                          onClick={handleSaveTextOnly}
                          loading={saving}
                          disabled={extractingText}
                        >
                          Lưu chỉ văn bản
                        </Button>
                        <Button
                          type="primary"
                          icon={<ArrowRight size={14} />}
                          iconPosition="end"
                          loading={extractingText}
                          onClick={handleNextAnnouncementStep}
                        >
                          Tiếp tục: Xem trước &amp; Đồng bộ
                        </Button>
                      </>
                    ) : (
                      <>
                        <Button onClick={() => setModalOpen(false)} disabled={saving}>
                          Hủy
                        </Button>
                        <Button
                          type="primary"
                          loading={saving}
                          onClick={() => form.submit()}
                        >
                          Xác nhận Lưu &amp; Công bố
                        </Button>
                      </>
                    )}
                  </Space>
                </div>
              )
            : undefined
        }
      >
        {isAnnouncementModal && (
          <div className="mb-4 pb-3 border-b border-slate-200">
            <Steps
              size="small"
              current={announcementStep}
              onChange={(step) => {
                if (step === 0) setAnnouncementStep(0);
                else handleNextAnnouncementStep();
              }}
              items={[
                { title: 'Soạn thảo thông báo' },
                { title: 'Xem trước & Đồng bộ lịch' },
              ]}
            />
          </div>
        )}

        <Form form={form} layout="vertical" onFinish={save}>
          <div className={isAnnouncementModal && announcementStep !== 0 ? 'hidden' : ''}>
          {/* Document Upload Area (kept for both modes) */}
          <div className="mb-4 rounded-xl border border-dashed border-slate-300 bg-slate-50/70 p-4">
            <Text strong className="text-slate-700 block mb-1">
              Đính kèm tệp văn bản (PDF hoặc Word):
            </Text>
            <Text type="secondary" className="text-xs block mb-3">
              Tải lên tài liệu (.pdf, .docx, .doc). Hệ thống sẽ tự động bóc tách nội dung văn bản để điền vào ô Nội dung bên dưới.
            </Text>

            {attachment ? (
              <div className="flex items-center justify-between p-2.5 bg-white border border-slate-200/80 rounded-lg">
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
                  className="bg-white hover:border-slate-400"
                >
                  <p className="ant-upload-drag-icon text-slate-400 mb-2">
                    <Inbox size={34} className="mx-auto" />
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

          <div className="grid gap-4 sm:grid-cols-2">
            <Form.Item
              name="category"
              label={isAnnouncementModal ? 'Loại thông báo' : 'Chủ đề quy chế'}
              rules={[{ required: true, message: 'Vui lòng chọn phân loại.' }]}
            >
              <Select
                options={isAnnouncementModal ? ANNOUNCEMENT_CATEGORY_OPTIONS : POLICY_CATEGORY_OPTIONS}
                placeholder={isAnnouncementModal ? 'Chọn loại thông báo' : 'Chọn chủ đề quy chế'}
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

          <div className="mb-4 rounded-xl border border-slate-200 bg-slate-50/70 px-3.5 py-2.5 text-xs text-slate-600">
            {isAnnouncementModal
              ? activeAnnouncementTemplate.helperNote
              : 'Văn bản này phục vụ công bố nội quy & Chatbot tra cứu; để đổi số liệu tính công/lương khác vui lòng cập nhật tại Cấu hình hệ thống / Lương & Chế độ.'}
          </div>

          <Form.Item
            name="title"
            label={isAnnouncementModal ? 'Tiêu đề thông báo' : 'Tên quy chế / nội quy'}
            rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập tiêu đề văn bản.' }]}
          >
            <Input
              maxLength={200}
              showCount
              placeholder={
                isAnnouncementModal
                  ? activeAnnouncementTemplate.titlePlaceholder
                  : 'VD: Quy chế Kiểm soát Thời gian Làm việc và Đi muộn'
              }
            />
          </Form.Item>

          {!editing && !isAnnouncementModal && (
            <Form.Item
              name="replacesPolicyId"
              label="Thay thế văn bản cũ (tùy chọn)"
              extra="Nếu chọn, văn bản cũ sẽ tự động ngừng áp dụng (giữ nguyên dữ liệu lịch sử) và không còn được Chatbot trích dẫn."
            >
              <Select
                allowClear
                showSearch
                optionFilterProp="label"
                placeholder="Chọn văn bản quy chế đang áp dụng cần thay thế (nếu có)"
                options={policies
                  .filter((p) => p.active && (p.documentType || 'POLICY') !== 'ANNOUNCEMENT')
                  .map((p) => ({
                    value: p.id,
                    label: `${p.title} (${getPolicyCategoryLabel(p.category)})`,
                  }))}
              />
            </Form.Item>
          )}

          <Form.Item name="summary" label="Tóm tắt ngắn gọn">
            <Input.TextArea
              rows={2}
              maxLength={500}
              showCount
              placeholder={
                isAnnouncementModal
                  ? activeAnnouncementTemplate.summaryPlaceholder
                  : 'Tóm tắt nội dung chính để hiển thị nhanh trên bảng danh sách...'
              }
            />
          </Form.Item>

          <Form.Item
            name="content"
            label={isAnnouncementModal ? 'Nội dung chi tiết thông báo' : 'Nội dung chi tiết quy chế'}
            rules={[{ required: true, whitespace: true, message: 'Nội dung văn bản không được để trống.' }]}
            extra="Nội dung này được lập chỉ mục để trả lời thắc mắc của nhân viên qua AI Chatbot."
          >
            <Input.TextArea
              rows={7}
              placeholder={
                isAnnouncementModal
                  ? activeAnnouncementTemplate.contentPlaceholder
                  : 'Nhập hoặc dán nội dung chi tiết quy chế tại đây, hoặc tải tệp PDF/Word ở trên để tự động điền...'
              }
            />
          </Form.Item>

          {/* MODE POLICY + CHẤM CÔNG: 2 tham số system_metadata */}
          {!isAnnouncementModal && selectedCategory === 'CHẤM CÔNG' && (
            <div className="my-4 rounded-xl border border-slate-200 bg-slate-50/70 p-4 space-y-3">
              <div className="flex items-center gap-2">
                <Sliders size={15} className="text-slate-600" />
                <Text strong className="text-slate-800 text-sm">
                  Tham số vận hành chấm công (tùy chọn đồng bộ)
                </Text>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <Form.Item name="gracePeriodMinutes" label="Phút ân hạn đi muộn" className="!mb-0">
                  <InputNumber style={{ width: '100%' }} min={0} max={120} addonAfter="phút" placeholder="VD: 15" />
                </Form.Item>
                <Form.Item name="standardWorkHours" label="Giờ chuẩn/ngày" className="!mb-0">
                  <InputNumber style={{ width: '100%' }} min={1} max={24} step={0.5} addonAfter="giờ/ngày" placeholder="VD: 8" />
                </Form.Item>
              </div>
              <div className="pt-2.5 border-t border-slate-200 space-y-2">
                <Form.Item name="syncOperationalParameters" valuePropName="checked" noStyle>
                  <Checkbox>
                    <span className="font-semibold text-slate-800 text-xs">
                      Xác nhận đồng bộ sang Cấu hình hệ thống
                    </span>
                  </Checkbox>
                </Form.Item>
                {watchSyncOperational && (
                  <p className="mb-0 rounded-lg border border-amber-200 bg-amber-50/90 px-2.5 py-1.5 text-xs text-amber-900">
                    Lưu ý trách nhiệm: Lưu Quy chế sẽ cập nhật trực tiếp tham số vận hành thực tế (<code>system_metadata</code>) áp dụng cho chấm công, tính công/lương &amp; Chatbot, và được ghi nhật ký kiểm toán (<code>audit_logs</code>).
                  </p>
                )}
              </div>
            </div>
          )}

          {/* MODE POLICY + LÀM THÊM GIỜ (OT): Hệ số tăng ca */}
          {!isAnnouncementModal && selectedCategory === 'LÀM THÊM GIỜ (OT)' && (
            <div className="my-4 rounded-xl border border-slate-200 bg-slate-50/70 p-4 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Sliders size={15} className="text-slate-600" />
                  <Text strong className="text-slate-800 text-sm">
                    Hệ số tăng ca áp dụng theo Quy chế
                  </Text>
                </div>
                <Button
                  size="small"
                  icon={<Plus size={13} />}
                  onClick={() => {
                    setReviewedOvertimeRates((prev) => [
                      ...prev,
                      { dayType: 'WORKDAY', timeBand: 'DAY', multiplier: 1.5 },
                    ]);
                    setSyncOvertimeRates(true);
                  }}
                >
                  Thêm mức tăng ca
                </Button>
              </div>

              {reviewedOvertimeRates.length > 0 && (
                <div className="space-y-2">
                  <div className="hidden sm:grid sm:grid-cols-12 gap-2 px-2.5 text-[11px] font-medium text-slate-500">
                    <div className="sm:col-span-4">Loại ngày</div>
                    <div className="sm:col-span-4">Khung giờ</div>
                    <div className="sm:col-span-4">Hệ số nhân</div>
                  </div>
                  {reviewedOvertimeRates.map((item, idx) => (
                    <div
                      key={`ot-rate-${idx}`}
                      className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-center bg-white p-2.5 rounded-lg border border-slate-200/80"
                    >
                      <div className="sm:col-span-4">
                        <Select
                          size="small"
                          style={{ width: '100%' }}
                          value={item.dayType}
                          options={OVERTIME_DAY_TYPE_OPTIONS}
                          onChange={(val) => {
                            const floor = minFloorForOtDayType(val);
                            setReviewedOvertimeRates((prev) =>
                              prev.map((row, i) =>
                                i === idx
                                  ? { ...row, dayType: val, multiplier: Math.max(Number(row.multiplier || 0), floor) }
                                  : row
                              )
                            );
                          }}
                        />
                      </div>
                      <div className="sm:col-span-4">
                        <Select
                          size="small"
                          style={{ width: '100%' }}
                          value={item.timeBand}
                          options={OVERTIME_TIME_BAND_OPTIONS}
                          onChange={(val) =>
                            setReviewedOvertimeRates((prev) =>
                              prev.map((row, i) => (i === idx ? { ...row, timeBand: val } : row))
                            )
                          }
                        />
                      </div>
                      <div className="sm:col-span-4 flex items-center gap-1.5">
                        <InputNumber
                          size="small"
                          style={{ width: '100%' }}
                          min={minFloorForOtDayType(item.dayType)}
                          max={10}
                          step={0.1}
                          precision={2}
                          addonAfter="lần"
                          value={item.multiplier}
                          onChange={(val) =>
                            setReviewedOvertimeRates((prev) =>
                              prev.map((row, i) => (i === idx ? { ...row, multiplier: val } : row))
                            )
                          }
                        />
                        <Button
                          size="small"
                          type="text"
                          danger
                          icon={<Trash2 size={14} />}
                          onClick={() => {
                            const next = reviewedOvertimeRates.filter((_, i) => i !== idx);
                            setReviewedOvertimeRates(next);
                            if (next.length === 0) setSyncOvertimeRates(false);
                          }}
                        />
                      </div>
                    </div>
                  ))}
                </div>
              )}

              <div className="pt-2.5 border-t border-slate-200 space-y-2">
                <Checkbox checked={syncOvertimeRates} onChange={(e) => setSyncOvertimeRates(e.target.checked)}>
                  <span className="font-semibold text-slate-800 text-xs">
                    Đồng bộ sang bảng Hệ số tăng ca
                  </span>
                </Checkbox>
                {syncOvertimeRates && (
                  <p className="mb-0 rounded-lg border border-amber-200 bg-amber-50/90 px-2.5 py-1.5 text-xs text-amber-900">
                    Lưu ý trách nhiệm: Lưu Quy chế sẽ cập nhật trực tiếp bảng hệ số tăng ca thực tế (<code>overtime_policies</code>) áp dụng cho tính lương OT &amp; Chatbot, và được ghi nhật ký kiểm toán (<code>audit_logs</code>).
                  </p>
                )}
              </div>
            </div>
          )}

          </div>

          {/* BƯỚC 2 (MODE ANNOUNCEMENT): Khối Xem trước, Chỉnh sửa & Nhập tay đồng bộ lịch */}
          {isAnnouncementModal && announcementStep === 1 && (
            <div className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50/70 px-3.5 py-2.5">
                <div className="min-w-0 flex-1">
                  <Text strong className="text-slate-800 text-sm block truncate">
                    {form.getFieldValue('title') || 'Thông báo mới'}
                  </Text>
                  <span className="text-[11px] text-slate-500">
                    AI chỉ gợi ý để bạn kiểm tra/chỉnh sửa — hệ thống chỉ đồng bộ đúng các dòng bạn bật bên dưới.
                  </span>
                </div>
                <Button
                  size="small"
                  type="primary"
                  ghost
                  icon={<Sparkles size={13} />}
                  loading={extractingText}
                  onClick={() => handleAnalyzeAnnouncementText(false)}
                >
                  Phân tích lại bằng AI
                </Button>
              </div>

              {pendingReviewPrompt && (
                <Alert
                  type="info"
                  showIcon
                  message="Đã tách lịch đề xuất từ nội dung thông báo"
                  description="Vui lòng kiểm tra, chỉnh sửa hoặc xóa dòng chưa đúng bên dưới rồi bấm Lưu & Công bố thông báo lần nữa để xác nhận đồng bộ."
                />
              )}

              {/* Nhóm 1: Ngày nghỉ lễ hưởng nguyên lương */}
              <div className="rounded-lg border border-slate-200/80 bg-white/80 p-3 space-y-2.5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <Checkbox
                    checked={syncHolidays}
                    onChange={(e) => {
                      setSyncHolidays(e.target.checked);
                      setHasAnalyzedContent(true);
                    }}
                  >
                    <span className="font-semibold text-slate-800 text-xs">
                      Đồng bộ Ngày nghỉ lễ hưởng nguyên lương ({reviewedHolidays.length} kỳ)
                    </span>
                  </Checkbox>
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
                          sourceSnippet: null,
                        },
                      ]);
                      setSyncHolidays(true);
                      setHasAnalyzedContent(true);
                    }}
                  >
                    Thêm kỳ nghỉ lễ
                  </Button>
                </div>

                {reviewedHolidays.length > 0 && (
                  <div className="space-y-2">
                    <div className="hidden sm:grid sm:grid-cols-12 gap-2 px-2 text-[11px] font-medium text-slate-500">
                      <div className="sm:col-span-4">Tên kỳ nghỉ lễ</div>
                      <div className="sm:col-span-3">Từ ngày</div>
                      <div className="sm:col-span-3">Đến ngày</div>
                      <div className="sm:col-span-2">Hệ số OT</div>
                    </div>
                    {reviewedHolidays.map((item, idx) => (
                      <div
                        key={`hol-${idx}`}
                        className="bg-white p-2.5 rounded-lg border border-slate-200/80 space-y-1.5"
                      >
                        <div className="grid grid-cols-1 sm:grid-cols-12 gap-2 items-center">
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
                              style={{ width: '100%' }}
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
                              style={{ width: '100%' }}
                              format="DD/MM/YYYY"
                              placeholder="Đến ngày"
                              value={item.endDate ? dayjs(item.endDate) : null}
                              onChange={(d) => {
                                const str = d ? d.format('YYYY-MM-DD') : null;
                                setReviewedHolidays((prev) => prev.map((row, i) => (i === idx ? { ...row, endDate: str } : row)));
                              }}
                            />
                          </div>
                          <div className="sm:col-span-2 flex items-center gap-1.5">
                            <InputNumber
                              size="small"
                              min={1}
                              max={5}
                              step={0.5}
                              value={item.payMultiplier ?? 3.0}
                              style={{ width: '100%' }}
                              onChange={(val) => {
                                setReviewedHolidays((prev) => prev.map((row, i) => (i === idx ? { ...row, payMultiplier: val } : row)));
                              }}
                            />
                            <Button
                              size="small"
                              type="text"
                              danger
                              icon={<Trash2 size={14} />}
                              onClick={() => {
                                const next = reviewedHolidays.filter((_, i) => i !== idx);
                                setReviewedHolidays(next);
                                if (next.length === 0) setSyncHolidays(false);
                              }}
                            />
                          </div>
                        </div>
                        {item.sourceSnippet && (
                          <div className="text-[11px] text-slate-400 italic truncate">
                            Trích từ: &ldquo;{item.sourceSnippet}&rdquo;
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </div>

              {/* Nhóm 2: Ngày đi làm bù / Nghỉ hoán đổi (áp dụng cho mọi ngày trong tuần: T7, CN, ngày thường...) */}
              <div className="rounded-lg border border-slate-200/80 bg-white/80 p-3 space-y-2.5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <Checkbox
                    checked={syncOverrides}
                    onChange={(e) => {
                      setSyncOverrides(e.target.checked);
                      setHasAnalyzedContent(true);
                    }}
                  >
                    <span className="font-semibold text-slate-800 text-xs">
                      Đồng bộ Đổi lịch làm — Đi làm bù / Nghỉ hoán đổi ({reviewedOverrides.length} ngày)
                    </span>
                  </Checkbox>
                  <div className="flex flex-wrap items-center gap-1.5">
                    <Button
                      size="small"
                      icon={<Plus size={13} />}
                      onClick={() => {
                        setReviewedOverrides((prev) => [
                          ...prev,
                          {
                            workDate: dayjs().format('YYYY-MM-DD'),
                            isWorkingDay: true,
                            reason: '',
                            sourceSnippet: null,
                          },
                        ]);
                        setSyncOverrides(true);
                        setHasAnalyzedContent(true);
                      }}
                    >
                      Ngày đi làm bù
                    </Button>
                    <Button
                      size="small"
                      icon={<Plus size={13} />}
                      onClick={() => {
                        setReviewedOverrides((prev) => [
                          ...prev,
                          {
                            workDate: dayjs().format('YYYY-MM-DD'),
                            isWorkingDay: false,
                            reason: '',
                            sourceSnippet: null,
                          },
                        ]);
                        setSyncOverrides(true);
                        setHasAnalyzedContent(true);
                      }}
                    >
                      Ngày nghỉ hoán đổi
                    </Button>
                  </div>
                </div>

                {(() => {
                  const rowWarnings = new Set(reviewedOverrides.map((r) => (r.scopeWarning || '').trim()).filter(Boolean));
                  const topWarnings = extractionWarnings.filter((w) => w && !rowWarnings.has(w.trim()));
                  if (topWarnings.length === 0) return null;
                  return (
                    <Alert
                      type="warning"
                      showIcon
                      className="mb-2"
                      message="Lưu ý từ phân tích AI"
                      description={
                        <ul className="list-disc pl-4 space-y-0.5 text-xs">
                          {topWarnings.map((w, i) => (
                            <li key={`ai-warn-${i}`}>{w}</li>
                          ))}
                        </ul>
                      }
                    />
                  );
                })()}

                {reviewedOverrides.length > 0 && (
                  <div className="space-y-2.5">
                    {reviewedOverrides.map((item, idx) => {
                      const isWorking = item.isWorkingDay !== false;
                      const missingDate = !item.workDate;
                      const hasAdvancedValues = Boolean(
                        item.shiftId
                        || item.overrideStartTime
                        || item.overrideEndTime
                        || (item.excusePayRate != null && Number(item.excusePayRate) < 1)
                        || item.allowRemoteWithoutGps
                        || item.waiveLate
                        || item.waiveEarlyLeave
                        || (!isWorking && item.countsInNominalWorkdays)
                        || (item.scopeWarning && item.scopeWarning.toLowerCase().includes('giờ'))
                      );
                      const showAdvanced = expandedOverrideRows[idx] ?? hasAdvancedValues;

                      return (
                        <div
                          key={`ov-${idx}`}
                          className={`p-3 rounded-xl border space-y-2.5 ${missingDate ? 'bg-amber-50/50 border-amber-400' : 'bg-white border-slate-200'}`}
                        >
                          <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
                            <div className="sm:col-span-3">
                              <label className="block text-[11px] font-medium text-slate-500 mb-1">Từ ngày</label>
                              <DatePicker
                                size="small"
                                status={missingDate ? 'error' : undefined}
                                style={{ width: '100%' }}
                                format="DD/MM/YYYY"
                                placeholder="Chọn ngày"
                                value={item.workDate ? dayjs(item.workDate) : null}
                                onChange={(d) => {
                                  const str = d ? d.format('YYYY-MM-DD') : null;
                                  setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, workDate: str, endDate: row.endDate || str } : row)));
                                }}
                              />
                            </div>
                            <div className="sm:col-span-3">
                              <label className="block text-[11px] font-medium text-slate-500 mb-1">Đến ngày</label>
                              <DatePicker
                                size="small"
                                style={{ width: '100%' }}
                                format="DD/MM/YYYY"
                                placeholder="Chọn ngày"
                                value={item.endDate ? dayjs(item.endDate) : (item.workDate ? dayjs(item.workDate) : null)}
                                onChange={(d) => {
                                  const str = d ? d.format('YYYY-MM-DD') : null;
                                  setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, endDate: str } : row)));
                                }}
                              />
                            </div>
                            <div className="sm:col-span-2">
                              <label className="block text-[11px] font-medium text-slate-500 mb-1">Chế độ</label>
                              <Select
                                size="small"
                                style={{ width: '100%' }}
                                value={isWorking}
                                options={[
                                  { value: true, label: 'Đi làm' },
                                  { value: false, label: 'Nghỉ / Ngừng' },
                                ]}
                                onChange={(val) => {
                                  setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? {
                                    ...row,
                                    isWorkingDay: val,
                                    countsInNominalWorkdays: val ? true : (row.countsInNominalWorkdays ?? false),
                                    exemptAnnualLeave: !val,
                                    otDayType: val ? 'WORKDAY' : 'REST_DAY',
                                  } : row)));
                                }}
                              />
                            </div>
                            <div className="sm:col-span-3">
                              <label className="block text-[11px] font-medium text-slate-500 mb-1">Phạm vi chi nhánh</label>
                              <Select
                                size="small"
                                allowClear
                                style={{ width: '100%' }}
                                placeholder="Toàn công ty"
                                value={item.branchId ?? null}
                                options={branches.map((b) => ({ value: b.id, label: b.branchName || b.name }))}
                                onChange={(val) => {
                                  setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, branchId: val ?? null } : row)));
                                }}
                              />
                            </div>
                            <div className="sm:col-span-1 flex justify-end">
                              <Button
                                size="small"
                                type="text"
                                danger
                                icon={<Trash2 size={14} />}
                                onClick={() => {
                                  const next = reviewedOverrides.filter((_, i) => i !== idx);
                                  setReviewedOverrides(next);
                                  if (next.length === 0) setSyncOverrides(false);
                                }}
                              />
                            </div>
                          </div>

                          <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
                            <div className="sm:col-span-8">
                              <label className="block text-[11px] font-medium text-slate-500 mb-1">Lý do / Nội dung điều chỉnh</label>
                              <Input
                                size="small"
                                value={item.reason}
                                placeholder="Nhập lý do điều chỉnh"
                                onChange={(e) => {
                                  const val = e.target.value;
                                  setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, reason: val } : row)));
                                }}
                              />
                            </div>
                            <div className="sm:col-span-4 flex justify-end">
                              <Button
                                size="small"
                                type="link"
                                icon={<Sliders size={12} />}
                                className="!px-1 !text-xs"
                                onClick={() => setExpandedOverrideRows((prev) => ({ ...prev, [idx]: !showAdvanced }))}
                              >
                                {showAdvanced ? 'Thu gọn tùy chọn giờ & miễn phạt' : 'Tùy chọn giờ, % lương & miễn phạt'}
                              </Button>
                            </div>
                          </div>

                          {showAdvanced && (
                            <div className="p-2.5 rounded-lg bg-slate-50 border border-slate-200/80 space-y-2.5">
                              <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
                                <div className="sm:col-span-3">
                                  <label className="block text-[11px] font-medium text-slate-500 mb-1">Ca áp dụng</label>
                                  <Select
                                    size="small"
                                    allowClear
                                    style={{ width: '100%' }}
                                    placeholder="Tất cả ca"
                                    value={item.shiftId ?? null}
                                    options={shifts.map((s) => ({ value: s.id, label: s.shiftName || s.name }))}
                                    onChange={(val) => {
                                      setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, shiftId: val ?? null } : row)));
                                    }}
                                  />
                                </div>
                                <div className="sm:col-span-3">
                                  <label className="block text-[11px] font-medium text-slate-500 mb-1">Hưởng phần miễn trừ</label>
                                  <InputNumber
                                    size="small"
                                    style={{ width: '100%' }}
                                    min={0}
                                    max={100}
                                    step={5}
                                    addonAfter="%"
                                    value={item.excusePayRate != null ? Math.round(Number(item.excusePayRate) * 100) : 100}
                                    onChange={(val) => {
                                      const rate = val != null ? Math.max(0, Math.min(100, Number(val))) / 100 : 1.0;
                                      setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, excusePayRate: rate } : row)));
                                    }}
                                  />
                                </div>
                                {isWorking && (
                                  <>
                                    <div className="sm:col-span-3">
                                      <label className="block text-[11px] font-medium text-slate-500 mb-1">Giờ vào hiệu lực</label>
                                      <TimePicker
                                        size="small"
                                        style={{ width: '100%' }}
                                        format="HH:mm"
                                        placeholder="Theo ca gốc"
                                        value={item.overrideStartTime ? dayjs(item.overrideStartTime, 'HH:mm') : null}
                                        onChange={(t) => {
                                          setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, overrideStartTime: t ? t.format('HH:mm') : null } : row)));
                                        }}
                                      />
                                    </div>
                                    <div className="sm:col-span-3">
                                      <label className="block text-[11px] font-medium text-slate-500 mb-1">Giờ ra hiệu lực</label>
                                      <TimePicker
                                        size="small"
                                        style={{ width: '100%' }}
                                        format="HH:mm"
                                        placeholder="Theo ca gốc"
                                        value={item.overrideEndTime ? dayjs(item.overrideEndTime, 'HH:mm') : null}
                                        onChange={(t) => {
                                          setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, overrideEndTime: t ? t.format('HH:mm') : null } : row)));
                                        }}
                                      />
                                    </div>
                                  </>
                                )}
                              </div>

                              <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs pt-1 border-t border-slate-200/60">
                                {isWorking ? (
                                  <>
                                    <Checkbox
                                      checked={Boolean(item.allowRemoteWithoutGps)}
                                      onChange={(e) => {
                                        setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, allowRemoteWithoutGps: e.target.checked } : row)));
                                      }}
                                    >
                                      Chấm công không cần GPS
                                    </Checkbox>
                                    <Checkbox
                                      checked={Boolean(item.waiveLate)}
                                      onChange={(e) => {
                                        setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, waiveLate: e.target.checked } : row)));
                                      }}
                                    >
                                      Miễn phạt đi muộn
                                    </Checkbox>
                                    <Checkbox
                                      checked={Boolean(item.waiveEarlyLeave)}
                                      onChange={(e) => {
                                        setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, waiveEarlyLeave: e.target.checked } : row)));
                                      }}
                                    >
                                      Miễn phạt về sớm
                                    </Checkbox>
                                  </>
                                ) : (
                                  <>
                                    <Checkbox
                                      checked={Boolean(item.countsInNominalWorkdays)}
                                      onChange={(e) => {
                                        setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, countsInNominalWorkdays: e.target.checked } : row)));
                                      }}
                                    >
                                      Tính vào công chuẩn tháng (ngừng việc)
                                    </Checkbox>
                                    <Checkbox
                                      checked={Boolean(item.exemptAnnualLeave)}
                                      onChange={(e) => {
                                        setReviewedOverrides((prev) => prev.map((row, i) => (i === idx ? { ...row, exemptAnnualLeave: e.target.checked } : row)));
                                      }}
                                    >
                                      Miễn trừ / hoàn phép năm
                                    </Checkbox>
                                  </>
                                )}
                              </div>
                            </div>
                          )}

                          {item.scopeWarning && (
                            <div className="text-[11px] font-medium text-amber-700 bg-amber-50 px-2.5 py-1.5 rounded-md border border-amber-200/80">
                              {item.scopeWarning}
                            </div>
                          )}
                          {item.sourceSnippet && (
                            <div className="text-[11px] text-slate-400 italic truncate">
                              Trích từ: &ldquo;{item.sourceSnippet}&rdquo;
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>

              {/* Hộp Dự báo tác động đồng bộ */}
              {(syncHolidays || syncOverrides) && (
                <div className="rounded-lg border border-indigo-200 bg-indigo-50/50 p-3 text-xs space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="font-semibold text-indigo-900">Dự báo tác động khi lưu</span>
                    {previewLoading && <Spin size="small" />}
                  </div>
                  {schedulePreview && (
                    <>
                      <div className="flex flex-wrap gap-2 text-slate-700">
                        {schedulePreview.holidayDaysCount > 0 && (
                          <Tag color="red">Nghỉ lễ: {schedulePreview.holidayDaysCount} ngày</Tag>
                        )}
                        {schedulePreview.compensatoryOffCount > 0 && (
                          <Tag color="gold">Nghỉ hoán đổi: {schedulePreview.compensatoryOffCount} ngày</Tag>
                        )}
                        {schedulePreview.compensatoryWorkdayCount > 0 && (
                          <Tag color="blue">Đi làm bù: {schedulePreview.compensatoryWorkdayCount} ngày</Tag>
                        )}
                        {schedulePreview.autoShiftsRemoved > 0 && (
                          <Tag color="purple">Dọn {schedulePreview.autoShiftsRemoved} ca mặc định</Tag>
                        )}
                        {schedulePreview.autoShiftsCreated > 0 && (
                          <Tag color="cyan">Bù {schedulePreview.autoShiftsCreated} ca làm việc</Tag>
                        )}
                        {schedulePreview.leaveDaysExempted > 0 && (
                          <Tag color="green">Hoàn {schedulePreview.leaveDaysExempted} ngày phép trùng</Tag>
                        )}
                      </div>
                      {Array.isArray(schedulePreview.warnings) && schedulePreview.warnings.length > 0 && (
                        <div className="space-y-1 pt-1">
                          {schedulePreview.warnings.map((w, i) => (
                            <Alert key={`warn-${i}`} type="warning" showIcon message={w} className="!py-1.5 !text-xs" />
                          ))}
                        </div>
                      )}
                    </>
                  )}
                </div>
              )}
            </div>
          )}

          {(!isAnnouncementModal || announcementStep === 0) && visibility === 'PRIVATE' && (
            <div className="mb-4 rounded-xl border border-slate-200 bg-slate-50/70 p-4 space-y-3">
              <Form.Item
                name="requiredPermission"
                label="Quyền cần có để xem"
                rules={[{ required: true, message: 'Chọn quyền được phép xem văn bản này.' }]}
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

          <div className={`${isAnnouncementModal && announcementStep !== 0 ? 'hidden' : ''} mt-4 grid gap-4 rounded-xl border border-slate-200 bg-slate-50/70 p-4 sm:grid-cols-3 sm:items-end`}>
            <Form.Item
              name="effectiveFrom"
              label={isAnnouncementModal ? activeAnnouncementTemplate.effectiveFromLabel : 'Có hiệu lực từ'}
              className="!mb-0"
            >
              <DatePicker style={{ width: '100%' }} format="DD/MM/YYYY" placeholder="Chọn ngày" />
            </Form.Item>
            <Form.Item
              name="effectiveTo"
              label={isAnnouncementModal ? activeAnnouncementTemplate.effectiveToLabel : 'Có hiệu lực đến'}
              className="!mb-0"
            >
              <DatePicker style={{ width: '100%' }} format="DD/MM/YYYY" placeholder="Không thời hạn" />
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
