import React, { useState, useEffect, useRef } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { userApi } from '../../api/userApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { organizationApi } from '../../api/organizationApi';
import { metadataApi } from '../../api/metadataApi';
import { compensationApi } from '../../api/compensationApi';
import {
  Camera,
  Upload,
  CheckCircle2,
  ArrowLeft,
  RefreshCw,
  ChevronDown,
  ChevronRight,
  X,
} from 'lucide-react';
import dayjs from 'dayjs';
import { AutoComplete, Form, Input, InputNumber, Select, App, DatePicker } from 'antd';
import { GENDER_OPTIONS, EMPLOYMENT_STATUS_OPTIONS, ANNUAL_LEAVE_CATEGORY_OPTIONS } from '../../utils/displayLabels';
import { normalizeCroppedFaceUrl, prepareFaceUploadImage } from '../../utils/faceImage';

export const AddUser = () => {
  const { message } = App.useApp();
  const navigate = useNavigate();
  const location = useLocation();
  const { hasPermission } = useAuth();
  const portal = location.pathname.split('/')[1];
  const listPath = portal === 'admin' ? '/manager/users' : `/${portal}/users`;
  const compensationPath = '/manager/compensation';
  const [branches, setBranches] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [jobTitles, setJobTitles] = useState([]);
  const [loadingDepts, setLoadingDepts] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();
  const selectedBranchId = Form.useWatch('branchId', form);
  const selectedDepartmentId = Form.useWatch('departmentId', form);
  const selectedStartDate = Form.useWatch('startDate', form);
  const employmentStatus = Form.useWatch('employmentStatus', form);
  const initialBaseSalary = Form.useWatch('initialBaseSalary', form);
  const salaryDecisionReference = Form.useWatch('salaryDecisionReference', form);
  const annualLeaveCategory = Form.useWatch('annualLeaveCategory', form);
  const initialAnnualLeaveDays = Form.useWatch('initialAnnualLeaveDays', form);
  const [roleBenchmark, setRoleBenchmark] = useState(null);
  const [showOptionalBenefits, setShowOptionalBenefits] = useState(false);

  const isFlexibleCheckInEligible = employmentStatus === 'PROBATION' || employmentStatus === 'INTERN';
  const currentYear = dayjs().year();
  const baseAnnualLeaveDays = annualLeaveCategory === 'ESPECIALLY_HAZARDOUS'
    ? 16
    : annualLeaveCategory === 'MINOR_OR_DISABLED_OR_HAZARDOUS'
      ? 14
      : 12;
  const effectiveRefStart = selectedStartDate || dayjs();
  const referenceMonths = (() => {
    if (employmentStatus === 'INTERN') return 0;
    if (effectiveRefStart.year() > currentYear) return 0;
    if (effectiveRefStart.year() < currentYear) return 12;
    return effectiveRefStart.date() <= 15
      ? (12 - effectiveRefStart.month())
      : (11 - effectiveRefStart.month());
  })();
  const referenceAnnualLeaveDays = employmentStatus === 'INTERN'
    ? 0
    : Math.ceil((baseAnnualLeaveDays * referenceMonths) / 12);
  const selectedDepartment = departments.find((d) => d.id === selectedDepartmentId);
  const canResolveBenchmark = hasPermission('policy:read')
    || hasPermission('contract:salary_read')
    || hasPermission('contract:salary_propose')
    || hasPermission('user:create')
    || hasPermission('user:onboard');

  // Face Enroll state
  const [enrollMode, setEnrollMode] = useState('upload'); // 'upload' | 'camera'
  const [previewImage, setPreviewImage] = useState(null);
  const [croppedFace, setCroppedFace] = useState(null);
  const [extracting, setExtracting] = useState(false);
  const [extractedFaceData, setExtractedFaceData] = useState(null);

  // Camera state
  const videoRef = useRef(null);
  const canvasRef = useRef(null);
  const [stream, setStream] = useState(null);

  const loadBranchDepartments = async (branchId) => {
    setLoadingDepts(true);
    try {
      const catalog = await organizationApi.getCatalog();
      const depts = (catalog.departments || []).filter((dept) =>
        dept.status === 'ACTIVE' && (!branchId || dept.branchId === Number(branchId))
      );
      setDepartments(depts);
      if (depts && depts.length > 0) {
        const currentDeptId = form.getFieldValue('departmentId');
        if (!currentDeptId || !depts.some((d) => d.id === currentDeptId)) {
          form.setFieldsValue({ departmentId: depts[0].id });
        }
      } else {
        form.setFieldsValue({ departmentId: undefined });
      }
    } catch (err) {
      console.error('Lỗi tải phòng ban theo chi nhánh:', err);
      setDepartments([]);
      form.setFieldsValue({ departmentId: undefined });
    } finally {
      setLoadingDepts(false);
    }
  };

  const fetchJobTitles = async () => {
    try {
      const res = await metadataApi.getAllJobTitles(true);
      const list = Array.isArray(res) ? res : (res?.data || []);
      const activeList = list.filter((j) => j.status === 'ACTIVE' || !j.status);
      activeList.sort((a, b) => (b.level || 1) - (a.level || 1));
      setJobTitles(activeList);
    } catch (err) {
      console.error('Lỗi tải chức danh:', err);
    }
  };

  const fetchBranches = async () => {
    try {
      const catalog = await organizationApi.getCatalog();
      const list = (catalog.branches || []).filter((branch) => branch.status === 'ACTIVE');
      setBranches(list);
      if (list.length > 0 && !form.getFieldValue('branchId')) {
        form.setFieldsValue({ branchId: list[0].id });
        loadBranchDepartments(list[0].id);
      }
    } catch (err) {
      console.error('Lỗi tải chi nhánh:', err);
    }
  };

  useEffect(() => {
    fetchJobTitles();
    fetchBranches();
  }, []);

  useEffect(() => {
    if (!canResolveBenchmark) return;
    let active = true;
    compensationApi.resolveRolePolicy({
      employmentStatus: employmentStatus || 'ACTIVE',
      domain: selectedDepartment?.domain || 'ALL',
      branchId: selectedBranchId || undefined,
      asOf: selectedStartDate ? selectedStartDate.format('YYYY-MM-DD') : undefined,
    }).then((res) => {
      if (active) setRoleBenchmark(res || null);
    }).catch(() => {
      if (active) setRoleBenchmark(null);
    });
    return () => { active = false; };
  }, [canResolveBenchmark, employmentStatus, selectedDepartment?.domain, selectedBranchId, selectedStartDate]);

  // Bật/tắt camera khi đổi tab
  useEffect(() => {
    if (enrollMode === 'camera') {
      navigator.mediaDevices
        ?.getUserMedia({ video: { width: 480, height: 480 } })
        .then((s) => {
          setStream(s);
          if (videoRef.current) videoRef.current.srcObject = s;
        })
        .catch(() => message.error('Không thể truy cập camera!'));
    } else {
      if (stream) {
        stream.getTracks().forEach((t) => t.stop());
        setStream(null);
      }
    }
    return () => {
      if (stream) stream.getTracks().forEach((t) => t.stop());
    };
  }, [enrollMode]);

  // Trích xuất khuôn mặt bằng AI
  const handleExtractFromFile = async (rawFile) => {
    if (!rawFile) return;
    setExtracting(true);
    try {
      const { file, dataUrl } = await prepareFaceUploadImage(rawFile);
      setPreviewImage(dataUrl);

      const formData = new FormData();
      formData.append('image', file);
      const res = await userApi.extractFace(formData);

      setExtractedFaceData(res);
      setCroppedFace(normalizeCroppedFaceUrl(res?.cropped_face));
      const vectorDim = res?.vector_dim || res?.face_encoding?.length;
      message.success(vectorDim ? `Trích xuất đặc trưng khuôn mặt ${vectorDim}-D thành công!` : 'Trích xuất đặc trưng khuôn mặt thành công!');
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.user.extractFaceFailed));
      setExtractedFaceData(null);
      setCroppedFace(null);
    } finally {
      setExtracting(false);
    }
  };

  const handleCaptureCamera = async () => {
    if (!videoRef.current || !canvasRef.current) return;
    const canvas = canvasRef.current;
    const video = videoRef.current;
    canvas.width = video.videoWidth || 480;
    canvas.height = video.videoHeight || 480;
    const ctx = canvas.getContext('2d');
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    const base64 = canvas.toDataURL('image/jpeg', 0.9);

    setPreviewImage(base64);

    // Chuyển base64 sang Blob/File để gửi lên API extract
    canvas.toBlob(async (blob) => {
      if (!blob) return;
      const file = new File([blob], 'enroll_capture.jpg', { type: 'image/jpeg' });
      setExtracting(true);
      try {
        const formData = new FormData();
        formData.append('image', file);
        const res = await userApi.extractFace(formData);
        setExtractedFaceData(res);
        setCroppedFace(normalizeCroppedFaceUrl(res?.cropped_face));
        const vectorDim = res?.vector_dim || res?.face_encoding?.length;
        message.success(vectorDim ? `Trích xuất đặc trưng khuôn mặt ${vectorDim}-D thành công!` : 'Trích xuất đặc trưng khuôn mặt thành công!');
      } catch (err) {
        message.error(getErrorMessage(err, UI_MESSAGES.user.extractFaceCameraFailed));
        setExtractedFaceData(null);
        setCroppedFace(null);
      } finally {
        setExtracting(false);
      }
    }, 'image/jpeg');
  };

  const handleFormSubmit = async (values) => {
    setSubmitting(true);
    try {
      const rawTitle = values.jobTitle?.trim() || '';
      const matchedTitle = jobTitles.find((item) =>
        (item.titleName || item.name || '').trim().toLowerCase() === rawTitle.toLowerCase()
      );
      const selectedDept = departments.find((d) => d.id === values.departmentId);

      const payload = {
        fullName: values.fullName?.trim(),
        citizenId: values.citizenId?.trim() || null,
        dateOfBirth: values.dateOfBirth ? values.dateOfBirth.format('YYYY-MM-DD') : null,
        gender: values.gender || null,
        phoneNumber: values.phoneNumber?.trim() || null,
        personalEmail: values.personalEmail?.trim()?.toLowerCase() || null,
        startDate: values.startDate ? values.startDate.format('YYYY-MM-DD') : null,
        employmentStatus: values.employmentStatus || 'ACTIVE',
        department: selectedDept ? selectedDept.departmentName : null,
        departmentEntity: values.departmentId ? { id: values.departmentId } : null,
        jobTitle: rawTitle,
        jobTitleEntity: matchedTitle ? { id: matchedTitle.id } : null,
        branch: values.branchId ? { id: values.branchId } : null,
        avatarBase64: previewImage || null,
        initialBaseSalary: values.initialBaseSalary ? Number(values.initialBaseSalary) : null,
        salaryDecisionReference: values.salaryDecisionReference?.trim() || null,
        annualLeaveCategory: values.annualLeaveCategory || 'NORMAL',
        initialAnnualLeaveDays: values.initialAnnualLeaveDays != null && values.initialAnnualLeaveDays !== ''
          ? Number(values.initialAnnualLeaveDays)
          : null,
      };

      const createdUser = await userApi.createUser(payload);
      const hasInitialSalary = Boolean(values.initialBaseSalary);
      const resolvedJobTitleId = createdUser?.jobTitleId || matchedTitle?.id || null;
      if (createdUser?.id && compensationPath && (hasPermission('contract:salary_read') || hasPermission('contract:salary_propose') || hasPermission('insurance:enrollment_manage') || hasPermission('salary:change_approve'))) {
        message.success(
          hasInitialSalary
            ? 'Đã tạo tài khoản và ghi nhận mức lương hợp đồng ban đầu có hiệu lực.'
            : 'Đã tạo tài khoản và tự động cấp email công vụ. Tiếp tục thiết lập lương và chế độ.'
        );
        navigate(compensationPath, {
          state: {
            employee: { id: createdUser.id, fullName: createdUser.fullName || payload.fullName },
            onboarding: true,
            jobTitleId: resolvedJobTitleId,
            domain: selectedDept?.domain || null,
          },
        });
      } else {
        message.success(
          hasInitialSalary
            ? 'Đã tạo tài khoản, ghi nhận mức lương hợp đồng ban đầu và gửi thông tin đăng nhập về email cá nhân.'
            : 'Đã tạo tài khoản và tự động cấp email công vụ. Thông tin đăng nhập đã được gửi về email cá nhân.'
        );
        navigate(listPath);
      }
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.user.createFailed));
    } finally {
      setSubmitting(false);
    }
  };

  const handleClearFace = () => {
    setPreviewImage(null);
    setCroppedFace(null);
    setExtractedFaceData(null);
  };

  const handleFormFailed = ({ errorFields }) => {
    const optionalFieldNames = new Set([
      'annualLeaveCategory',
      'initialAnnualLeaveDays',
      'initialBaseSalary',
      'salaryDecisionReference',
    ]);
    if (errorFields?.some((field) => optionalFieldNames.has(field.name?.[0]))) {
      setShowOptionalBenefits(true);
    }
  };

  const isSalaryOutOfRange = initialBaseSalary != null
    && roleBenchmark?.minBaseSalary != null
    && roleBenchmark?.maxBaseSalary != null
    && (roleBenchmark?.branchMinimumWage == null || Number(initialBaseSalary) >= Number(roleBenchmark.branchMinimumWage))
    && (Number(initialBaseSalary) < Number(roleBenchmark.minBaseSalary) || Number(initialBaseSalary) > Number(roleBenchmark.maxBaseSalary));

  const leaveSummaryLabel = initialAnnualLeaveDays != null && initialAnnualLeaveDays !== ''
    ? `${initialAnnualLeaveDays} ngày`
    : employmentStatus === 'INTERN'
      ? '0 ngày (mặc định)'
      : `Tự tính (${referenceAnnualLeaveDays} ngày)`;

  const salarySummaryLabel = initialBaseSalary
    ? `${Number(initialBaseSalary).toLocaleString('vi-VN')} đ/tháng`
    : 'Thiết lập sau';

  return (
    <div className="mx-auto max-w-6xl space-y-5 pb-10">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800">Thêm Nhân Viên Mới</h2>
          <p className="text-xs text-slate-500 mt-1">
            Tạo hồ sơ nhân sự, phân bổ vị trí công tác và đăng ký khuôn mặt Face ID.
          </p>
        </div>
        <button
          type="button"
          onClick={() => navigate(listPath)}
          className="inline-flex items-center gap-1.5 self-start sm:self-auto px-3.5 py-2 rounded-xl border border-slate-200 bg-white hover:bg-slate-50 text-xs font-semibold text-slate-700 transition"
        >
          <ArrowLeft size={15} />
          <span>Quay lại danh sách</span>
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Left Column: Main Form */}
        <div className="lg:col-span-8 bg-white rounded-xl border border-slate-200 shadow-xs">
          <Form
            form={form}
            layout="vertical"
            size="large"
            requiredMark="optional"
            initialValues={{ employmentStatus: 'ACTIVE', gender: 'MALE', annualLeaveCategory: 'NORMAL' }}
            onFinish={handleFormSubmit}
            onFinishFailed={handleFormFailed}
          >
            {/* Section 1: Personal Info */}
            <div className="p-5 sm:p-6">
              <h3 className="text-xs font-bold text-slate-500 uppercase tracking-wider mb-4">
                1. Thông tin cá nhân
              </h3>

              <div className="grid grid-cols-1 md:grid-cols-3 gap-x-4">
                <Form.Item
                  name="fullName"
                  label="Họ và tên"
                  className="md:col-span-2 mb-4"
                  rules={[{ required: true, message: 'Vui lòng nhập họ và tên' }]}
                >
                  <Input placeholder="Ví dụ: Nguyễn Văn A" />
                </Form.Item>

                <Form.Item
                  name="gender"
                  label="Giới tính"
                  className="mb-4"
                  rules={[{ required: true, message: 'Vui lòng chọn giới tính' }]}
                >
                  <Select placeholder="Chọn giới tính" options={GENDER_OPTIONS} />
                </Form.Item>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-3 gap-x-4">
                <Form.Item
                  name="dateOfBirth"
                  label="Ngày sinh"
                  className="mb-4"
                  rules={[{ required: true, message: 'Vui lòng chọn ngày sinh' }]}
                >
                  <DatePicker style={{ width: '100%' }} format="DD/MM/YYYY" placeholder="DD/MM/YYYY" />
                </Form.Item>

                <Form.Item
                  name="citizenId"
                  label="Số CCCD"
                  className="mb-4"
                  rules={[
                    { required: true, message: 'Vui lòng nhập số CCCD' },
                    { pattern: /^[0-9]{9,12}$/, message: 'Gồm 9 đến 12 chữ số' },
                  ]}
                >
                  <Input placeholder="001201012345" maxLength={12} />
                </Form.Item>

                <Form.Item
                  name="phoneNumber"
                  label="Số điện thoại"
                  className="mb-4"
                  rules={[
                    { required: true, message: 'Vui lòng nhập số điện thoại' },
                    { pattern: /^[0-9]{10,11}$/, message: 'Gồm 10 đến 11 chữ số' },
                  ]}
                >
                  <Input placeholder="0912345678" maxLength={11} />
                </Form.Item>
              </div>

              <Form.Item
                name="personalEmail"
                label="Email cá nhân"
                className="mb-0"
                rules={[
                  { required: true, type: 'email', message: 'Vui lòng nhập email hợp lệ' },
                ]}
                extra={<span className="text-xs text-slate-500">Thông tin tài khoản công ty và hướng dẫn kích hoạt sẽ gửi tới email này.</span>}
              >
                <Input placeholder="nguyenvana@gmail.com" />
              </Form.Item>
            </div>

            {/* Section 2: Work Position */}
            <div className="p-5 sm:p-6 border-t border-slate-100">
              <h3 className="text-xs font-bold text-slate-500 uppercase tracking-wider mb-4">
                2. Vị trí công tác
              </h3>

              <div className="grid grid-cols-1 md:grid-cols-3 gap-x-4">
                <Form.Item
                  name="branchId"
                  label="Chi nhánh"
                  className="mb-4"
                  rules={[{ required: true, message: 'Vui lòng chọn chi nhánh' }]}
                >
                  <Select
                    placeholder="Chọn chi nhánh"
                    showSearch
                    optionFilterProp="label"
                    onChange={(val) => loadBranchDepartments(val)}
                    onOpenChange={(open) => {
                      if (open && branches.length === 0) fetchBranches();
                    }}
                    options={branches.map((b) => ({
                      value: b.id,
                      label: b.branchName || b.name,
                    }))}
                  />
                </Form.Item>

                <Form.Item
                  name="departmentId"
                  label="Phòng ban"
                  className="mb-4"
                  rules={[{ required: true, message: 'Vui lòng chọn phòng ban' }]}
                >
                  <Select
                    placeholder={loadingDepts ? 'Đang tải...' : 'Chọn phòng ban'}
                    loading={loadingDepts}
                    showSearch
                    optionFilterProp="label"
                    onOpenChange={(open) => {
                      if (open && departments.length === 0) {
                        loadBranchDepartments(form.getFieldValue('branchId'));
                      }
                    }}
                    options={departments.map((d) => ({
                      value: d.id,
                      label: d.departmentName,
                    }))}
                  />
                </Form.Item>

                <Form.Item
                  name="jobTitle"
                  label="Chức danh"
                  className="mb-4"
                  rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập hoặc chọn chức danh' }]}
                >
                  <AutoComplete
                    placeholder="VD: Nhân viên, Kỹ sư..."
                    options={jobTitles.map((item) => {
                      const title = item.titleName || item.name || item.titleCode;
                      return { value: title, label: title };
                    })}
                    filterOption={(inputValue, option) =>
                      (option?.value || '').toLowerCase().includes((inputValue || '').toLowerCase())
                    }
                    onFocus={() => {
                      if (jobTitles.length === 0) fetchJobTitles();
                    }}
                  />
                </Form.Item>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-x-4">
                <Form.Item
                  name="employmentStatus"
                  label="Loại hợp đồng"
                  className="mb-0"
                  rules={[{ required: true, message: 'Vui lòng chọn loại hợp đồng' }]}
                >
                  <Select placeholder="Chọn loại hợp đồng" options={EMPLOYMENT_STATUS_OPTIONS} />
                </Form.Item>

                <Form.Item
                  name="startDate"
                  label="Ngày bắt đầu làm việc"
                  className="mb-0"
                  rules={[{ required: true, message: 'Vui lòng chọn ngày bắt đầu làm việc' }]}
                >
                  <DatePicker style={{ width: '100%' }} format="DD/MM/YYYY" placeholder="DD/MM/YYYY" />
                </Form.Item>
              </div>

              {isFlexibleCheckInEligible && (
                <div className="mt-3 flex items-center gap-1.5 text-xs text-emerald-700">
                  <CheckCircle2 size={14} className="shrink-0" />
                  <span>Tự động áp dụng check-in / check-out linh hoạt cho {employmentStatus === 'INTERN' ? 'Thực tập sinh' : 'Thử việc'}.</span>
                </div>
              )}
            </div>

            {/* Section 3: Collapsible Optional Benefits (Leave & Initial Salary) */}
            <div className="border-t border-slate-100">
              <button
                type="button"
                onClick={() => setShowOptionalBenefits((prev) => !prev)}
                aria-expanded={showOptionalBenefits}
                className="w-full px-5 sm:px-6 py-4 flex items-center justify-between gap-3 text-left hover:bg-slate-50/80 transition"
              >
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    {showOptionalBenefits ? (
                      <ChevronDown size={16} className="text-slate-500 shrink-0" />
                    ) : (
                      <ChevronRight size={16} className="text-slate-500 shrink-0" />
                    )}
                    <span className="text-xs font-bold text-slate-700 uppercase tracking-wider">
                      3. Phép năm &amp; Lương ban đầu
                    </span>
                    <span className="text-[11px] font-medium text-slate-400">(Tùy chọn)</span>
                  </div>
                  {!showOptionalBenefits && (
                    <p className="text-xs text-slate-500 mt-1 pl-6 truncate">
                      Phép năm {currentYear}: <span className="font-medium text-slate-700">{leaveSummaryLabel}</span>
                      {' · '}
                      Lương: <span className="font-medium text-slate-700">{salarySummaryLabel}</span>
                    </p>
                  )}
                </div>
                <span className="text-xs font-semibold text-indigo-600 shrink-0">
                  {showOptionalBenefits ? 'Thu gọn' : 'Tùy chỉnh'}
                </span>
              </button>

              <div className={showOptionalBenefits ? 'px-5 sm:px-6 pb-6 pt-1 space-y-5' : 'hidden'}>
                {/* Annual Leave */}
                <div className="space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-slate-700">
                      Quỹ phép năm {currentYear}
                    </span>
                    <button
                      type="button"
                      onClick={() => form.setFieldValue('initialAnnualLeaveDays', referenceAnnualLeaveDays)}
                      className="text-xs font-semibold text-indigo-600 hover:text-indigo-700 transition"
                    >
                      Điền mức tham khảo ({referenceAnnualLeaveDays} ngày)
                    </button>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-x-4">
                    <Form.Item name="annualLeaveCategory" label="Nhóm phép năm" className="mb-0">
                      <Select options={ANNUAL_LEAVE_CATEGORY_OPTIONS} disabled={employmentStatus === 'INTERN'} />
                    </Form.Item>

                    <Form.Item name="initialAnnualLeaveDays" label="Số ngày phép ban đầu" className="mb-0">
                      <InputNumber
                        style={{ width: '100%' }}
                        min={0}
                        max={366}
                        precision={0}
                        addonAfter="ngày"
                        placeholder={employmentStatus === 'INTERN' ? 'Mặc định: 0' : `Để trống = ${referenceAnnualLeaveDays}`}
                      />
                    </Form.Item>
                  </div>
                </div>

                {/* Initial Contract Salary */}
                <div className="pt-4 border-t border-slate-100 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-slate-700">
                      Lương hợp đồng ban đầu
                    </span>
                    {roleBenchmark?.referenceBaseSalary != null && (
                      <button
                        type="button"
                        onClick={() => form.setFieldValue('initialBaseSalary', Number(roleBenchmark.referenceBaseSalary))}
                        className="text-xs font-semibold text-indigo-600 hover:text-indigo-700 transition"
                      >
                        Điền mức chuẩn ({Number(roleBenchmark.referenceBaseSalary).toLocaleString('vi-VN')} đ)
                      </button>
                    )}
                  </div>

                  {roleBenchmark && (roleBenchmark.minBaseSalary != null || roleBenchmark.monthlyAllowance != null || roleBenchmark.branchMinimumWage != null) && (
                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1 rounded-lg bg-slate-50 border border-slate-200/80 px-3 py-2 text-xs text-slate-600">
                      {roleBenchmark.minBaseSalary != null && roleBenchmark.maxBaseSalary != null && (
                        <span>
                          Khung tham khảo:{' '}
                          <strong className="text-slate-800">
                            {Number(roleBenchmark.minBaseSalary).toLocaleString('vi-VN')} – {Number(roleBenchmark.maxBaseSalary).toLocaleString('vi-VN')} đ
                          </strong>
                        </span>
                      )}
                      {roleBenchmark.monthlyAllowance != null && (
                        <span>
                          Phụ cấp: <strong className="text-slate-800">{Number(roleBenchmark.monthlyAllowance).toLocaleString('vi-VN')} đ/tháng</strong>
                        </span>
                      )}
                      {roleBenchmark.branchMinimumWage != null && (
                        <span>
                          Sàn vùng: <strong className="text-slate-800">{Number(roleBenchmark.branchMinimumWage).toLocaleString('vi-VN')} đ</strong>
                        </span>
                      )}
                    </div>
                  )}

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-x-4">
                    <Form.Item
                      name="initialBaseSalary"
                      label="Lương cơ bản"
                      dependencies={['salaryDecisionReference']}
                      rules={[
                        {
                          validator: (_, value) => {
                            if (!value && salaryDecisionReference?.trim()) {
                              return Promise.reject(new Error('Vui lòng nhập mức lương ban đầu'));
                            }
                            if (value && roleBenchmark?.branchMinimumWage != null
                                && Number(value) < Number(roleBenchmark.branchMinimumWage)) {
                              return Promise.reject(new Error(
                                `Không thấp hơn sàn tối thiểu vùng (${Number(roleBenchmark.branchMinimumWage).toLocaleString('vi-VN')} đ)`
                              ));
                            }
                            return Promise.resolve();
                          },
                        },
                      ]}
                      className="mb-0"
                    >
                      <InputNumber
                        style={{ width: '100%' }}
                        min={1}
                        precision={0}
                        addonAfter="VNĐ"
                        formatter={(value) => (value ? `${value}`.replace(/\B(?=(\d{3})+(?!\d))/g, '.') : '')}
                        parser={(value) => (value || '').replace(/\./g, '')}
                        placeholder={roleBenchmark?.referenceBaseSalary != null
                          ? `VD: ${Number(roleBenchmark.referenceBaseSalary).toLocaleString('vi-VN')}`
                          : 'VD: 15.000.000'}
                      />
                    </Form.Item>

                    <Form.Item
                      name="salaryDecisionReference"
                      label="Số hợp đồng / Quyết định"
                      className="mb-0"
                    >
                      <Input placeholder="VD: HDLD-2026-001 (tùy chọn)" maxLength={255} />
                    </Form.Item>
                  </div>

                  {isSalaryOutOfRange && (
                    <p className="text-xs text-amber-700">
                      Mức lương nằm ngoài khung tham khảo ({Number(roleBenchmark.minBaseSalary).toLocaleString('vi-VN')} – {Number(roleBenchmark.maxBaseSalary).toLocaleString('vi-VN')} đ), vẫn có thể lưu theo thỏa thuận.
                    </p>
                  )}
                </div>
              </div>
            </div>

            {/* Form Footer Actions */}
            <div className="px-5 sm:px-6 py-4 bg-slate-50/70 border-t border-slate-200 rounded-b-xl flex items-center justify-end gap-3">
              <button
                type="button"
                onClick={() => navigate(listPath)}
                className="px-4 py-2 border border-slate-300 bg-white rounded-lg text-sm font-medium text-slate-700 hover:bg-slate-50 transition"
              >
                Hủy bỏ
              </button>
              <button
                type="submit"
                disabled={submitting}
                className="px-5 py-2 bg-indigo-600 hover:bg-indigo-700 rounded-lg text-sm font-semibold text-white shadow-xs disabled:opacity-50 transition"
              >
                {submitting ? 'Đang tạo tài khoản...' : 'Tạo tài khoản'}
              </button>
            </div>
          </Form>
        </div>

        {/* Right Column: Face Enrollment (Sticky, matches content height) */}
        <div className="lg:col-span-4 lg:sticky lg:top-4 bg-white p-5 rounded-xl border border-slate-200 shadow-xs space-y-4">
          <div className="flex items-start justify-between gap-2">
            <div>
              <h3 className="text-xs font-bold text-slate-700 uppercase tracking-wider">
                Đăng ký Face ID
              </h3>
              <p className="text-xs text-slate-500 mt-0.5">Tùy chọn, có thể bổ sung sau</p>
            </div>
            {extractedFaceData && (
              <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2 py-0.5 text-[11px] font-semibold text-emerald-700">
                <CheckCircle2 size={12} /> Hợp lệ
              </span>
            )}
          </div>

          {/* Mode Switcher */}
          <div className="grid grid-cols-2 bg-slate-100 p-1 rounded-lg gap-1">
            <button
              type="button"
              onClick={() => setEnrollMode('upload')}
              className={`py-1.5 rounded-md text-xs font-semibold transition flex items-center justify-center gap-1.5 ${
                enrollMode === 'upload' ? 'bg-white text-indigo-600 shadow-xs' : 'text-slate-600 hover:text-slate-800'
              }`}
            >
              <Upload size={14} /> Tải ảnh lên
            </button>
            <button
              type="button"
              onClick={() => setEnrollMode('camera')}
              className={`py-1.5 rounded-md text-xs font-semibold transition flex items-center justify-center gap-1.5 ${
                enrollMode === 'camera' ? 'bg-white text-indigo-600 shadow-xs' : 'text-slate-600 hover:text-slate-800'
              }`}
            >
              <Camera size={14} /> Chụp trực tiếp
            </button>
          </div>

          {/* Upload View */}
          {enrollMode === 'upload' && (
            <label className="border-2 border-dashed border-slate-200 hover:border-indigo-400 rounded-xl px-4 py-8 flex flex-col items-center justify-center cursor-pointer transition bg-slate-50/50 text-center">
              <Upload size={24} className="text-slate-400 mb-2" />
              <span className="text-xs font-semibold text-slate-700">Chọn ảnh chân dung</span>
              <span className="text-[11px] text-slate-400 mt-1">JPG, PNG tối đa 4MB</span>
              <input
                type="file"
                accept="image/*"
                className="hidden"
                onChange={(e) => {
                  if (e.target.files?.[0]) handleExtractFromFile(e.target.files[0]);
                }}
              />
            </label>
          )}

          {/* Camera View */}
          {enrollMode === 'camera' && (
            <div className="space-y-3">
              <div className="aspect-square bg-slate-900 rounded-xl overflow-hidden relative flex items-center justify-center">
                <video
                  ref={videoRef}
                  autoPlay
                  playsInline
                  muted
                  className="w-full h-full object-cover"
                  style={{ transform: 'scaleX(-1)' }}
                />
                <canvas ref={canvasRef} className="hidden" />
                <div className="absolute inset-0 pointer-events-none flex items-center justify-center">
                  <div className="w-36 h-48 rounded-[50%] border-2 border-dashed border-white/60" />
                </div>
              </div>
              <button
                type="button"
                onClick={handleCaptureCamera}
                disabled={extracting}
                className="w-full py-2 bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg text-xs font-semibold transition flex items-center justify-center gap-1.5 disabled:opacity-50"
              >
                <Camera size={15} /> Chụp &amp; nhận diện
              </button>
            </div>
          )}

          {/* Loading Indicator */}
          {extracting && (
            <div className="p-2.5 bg-indigo-50 border border-indigo-100 rounded-lg text-xs text-indigo-700 flex items-center justify-center gap-2">
              <RefreshCw size={14} className="animate-spin shrink-0" />
              <span>Đang trích xuất khuôn mặt...</span>
            </div>
          )}

          {/* Preview Cropped Face */}
          {croppedFace && (
            <div className="p-3 bg-slate-50 rounded-xl border border-slate-200 flex items-center gap-3">
              <img
                src={croppedFace}
                alt="Khuôn mặt đã nhận diện"
                className="w-16 h-16 rounded-lg object-cover border border-emerald-500 shrink-0"
              />
              <div className="min-w-0 flex-1">
                <div className="text-xs font-semibold text-slate-800">Đã nhận diện khuôn mặt</div>
                <div className="text-[11px] text-slate-500 mt-0.5">Sẵn sàng dùng cho chấm công</div>
              </div>
              <button
                type="button"
                onClick={handleClearFace}
                aria-label="Xóa ảnh khuôn mặt"
                className="p-1.5 rounded-lg text-slate-400 hover:text-rose-600 hover:bg-rose-50 transition"
              >
                <X size={15} />
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
