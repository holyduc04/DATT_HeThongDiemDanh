import React, { useState, useEffect, useRef } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { userApi } from '../../api/userApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { organizationApi } from '../../api/organizationApi';
import { metadataApi } from '../../api/metadataApi';
import { compensationApi } from '../../api/compensationApi';
import {
  UserPlus,
  Camera,
  Upload,
  CheckCircle2,
  ArrowLeft,
  RefreshCw,
} from 'lucide-react';
import dayjs from 'dayjs';
import { AutoComplete, Form, Input, InputNumber, Select, App, DatePicker } from 'antd';
import { GENDER_OPTIONS, EMPLOYMENT_STATUS_OPTIONS, ANNUAL_LEAVE_CATEGORY_OPTIONS, getAllowanceDomainLabel } from '../../utils/displayLabels';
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
  const [roleBenchmark, setRoleBenchmark] = useState(null);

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

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="flex items-center justify-between bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <button
            onClick={() => navigate(listPath)}
            className="inline-flex items-center gap-1 text-xs font-semibold text-slate-500 hover:text-slate-800 mb-1"
          >
            <ArrowLeft size={14} /> Quay lại
          </button>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <UserPlus className="text-indigo-600" size={22} />
            <span>Thêm Mới Nhân Viên & Thiết Lập Tài Khoản</span>
          </h2>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Left Column: Form Info */}
        <div className="lg:col-span-7 bg-white p-6 rounded-2xl border border-slate-200 shadow-xs">
          <h3 className="text-sm font-bold text-slate-800 pb-3 mb-4 border-b border-slate-100 uppercase tracking-wider">
            1. Thông tin cá nhân & định danh
          </h3>

          <Form
            form={form}
            layout="vertical"
            initialValues={{ employmentStatus: 'ACTIVE', gender: 'MALE', annualLeaveCategory: 'NORMAL' }}
            onFinish={handleFormSubmit}
          >
            <Form.Item
              name="fullName"
              label="Họ và tên nhân viên"
              rules={[{ required: true, message: 'Vui lòng nhập họ và tên!' }]}
            >
              <Input placeholder="Ví dụ: Nguyễn Văn A" />
            </Form.Item>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Form.Item
                name="citizenId"
                label="Số CCCD / Mã định danh"
                rules={[
                  { required: true, message: 'Vui lòng nhập số CCCD!' },
                  { pattern: /^[0-9]{9,12}$/, message: 'Số CCCD gồm 9 đến 12 chữ số!' },
                ]}
              >
                <Input placeholder="001201012345" maxLength={12} />
              </Form.Item>

              <Form.Item
                name="gender"
                label="Giới tính"
                rules={[{ required: true, message: 'Vui lòng chọn giới tính!' }]}
              >
                <Select placeholder="Chọn giới tính" options={GENDER_OPTIONS} />
              </Form.Item>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Form.Item
                name="dateOfBirth"
                label="Ngày sinh"
                rules={[{ required: true, message: 'Vui lòng chọn ngày sinh!' }]}
              >
                <DatePicker className="w-full" format="DD/MM/YYYY" placeholder="Chọn ngày sinh" />
              </Form.Item>

              <Form.Item
                name="phoneNumber"
                label="Số điện thoại cá nhân"
                rules={[
                  { required: true, message: 'Vui lòng nhập số điện thoại!' },
                  { pattern: /^[0-9]{10,11}$/, message: 'Số điện thoại gồm 10 đến 11 chữ số!' },
                ]}
              >
                <Input placeholder="0912345678" maxLength={11} />
              </Form.Item>
            </div>

            <Form.Item
              name="personalEmail"
              label="Email cá nhân (Nhận tài khoản & link kích hoạt)"
              rules={[
                { required: true, type: 'email', message: 'Vui lòng nhập email cá nhân hợp lệ!' },
              ]}
              extra="Hệ thống sẽ gửi thông tin tài khoản công ty và hướng dẫn kích hoạt mật khẩu tới email này."
            >
              <Input placeholder="nguyenvana@gmail.com" />
            </Form.Item>

            <h3 className="text-sm font-bold text-slate-800 pb-2 pt-2 mb-3 border-b border-slate-100 uppercase tracking-wider">
              2. Vị trí công tác & Quan hệ lao động
            </h3>

            {/* Phân cấp: Chi nhánh -> Chức danh */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Form.Item
                name="branchId"
                label="Chi nhánh làm việc"
                rules={[{ required: true, message: 'Vui lòng chọn chi nhánh!' }]}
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
                name="jobTitle"
                label="Chức danh"
                rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập hoặc chọn chức danh!' }]}
              >
                <AutoComplete
                  placeholder="Nhập tay hoặc chọn chức danh (VD: Senior Backend, Nhân viên...)"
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

            {/* Domain nghiệp vụ lấy từ phòng ban, độc lập với chức danh. */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Form.Item
                name="departmentId"
                label="Phòng ban trực thuộc"
                rules={[{ required: true, message: 'Vui lòng chọn phòng ban của chi nhánh!' }]}
                extra={<span className="text-slate-500 text-xs">* Phòng ban xác định domain nghiệp vụ của tài khoản mới.</span>}
              >
                <Select
                  placeholder={
                    loadingDepts
                      ? 'Đang tải phòng ban...'
                      : 'Chọn phòng ban của chi nhánh'
                  }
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
                name="employmentStatus"
                label="Loại hợp đồng"
                rules={[{ required: true, message: 'Vui lòng chọn loại hợp đồng!' }]}
              >
                <Select placeholder="Chọn loại hợp đồng" options={EMPLOYMENT_STATUS_OPTIONS} />
              </Form.Item>
            </div>

            {isFlexibleCheckInEligible && (
              <div className="p-3 bg-emerald-50 border border-emerald-200 rounded-xl text-xs text-emerald-800 flex items-start gap-2 -mt-1 mb-4">
                <CheckCircle2 size={16} className="text-emerald-600 shrink-0 mt-0.5" />
                <div>
                  <span className="font-semibold text-emerald-900">
                    Chính sách {employmentStatus === 'INTERN' ? 'Thực tập sinh' : 'Thử việc'}:
                  </span>{' '}
                  Tự động kích hoạt quyền check-in / check-out linh hoạt trước khi hết ca.
                </div>
              </div>
            )}

            <Form.Item
              name="startDate"
              label="Ngày bắt đầu làm việc"
              rules={[{ required: true, message: 'Vui lòng chọn ngày bắt đầu làm việc!' }]}
            >
              <DatePicker className="w-full" format="DD/MM/YYYY" placeholder="Chọn ngày vào làm" />
            </Form.Item>

            <div className="mb-4 rounded-2xl border border-emerald-200 bg-emerald-50/40 p-4 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h4 className="text-xs font-bold uppercase tracking-wider text-emerald-900">
                    Quỹ phép năm ban đầu (Năm {currentYear})
                  </h4>
                  <p className="text-[11px] text-slate-600 mt-0.5">
                    {employmentStatus === 'INTERN'
                      ? 'Thực tập sinh mặc định không áp dụng quỹ phép năm (0 ngày). HR vẫn có thể nhập số ngày riêng nếu công ty cấp phép.'
                      : `Hệ thống tính tham khảo theo ngày vào làm (${referenceMonths} tháng × ${baseAnnualLeaveDays}/12 = ${referenceAnnualLeaveDays} ngày). HR có thể giữ trống để dùng mức tham khảo hoặc tự nhập số ngày phép.`}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => form.setFieldValue('initialAnnualLeaveDays', referenceAnnualLeaveDays)}
                  className="px-2.5 py-1 rounded-lg bg-emerald-100 hover:bg-emerald-200 text-emerald-900 font-semibold text-[11px] transition shrink-0"
                >
                  Điền mức tham khảo ({referenceAnnualLeaveDays} ngày)
                </button>
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <Form.Item name="annualLeaveCategory" label="Nhóm quyền phép năm" className="mb-0">
                  <Select options={ANNUAL_LEAVE_CATEGORY_OPTIONS} disabled={employmentStatus === 'INTERN'} />
                </Form.Item>
                <Form.Item
                  name="initialAnnualLeaveDays"
                  label="Số ngày phép cấp ban đầu (Tham khảo / Tùy chỉnh)"
                  className="mb-0"
                >
                  <InputNumber
                    className="w-full"
                    min={0}
                    max={366}
                    precision={0}
                    placeholder={employmentStatus === 'INTERN' ? 'Mặc định: 0 ngày' : `Để trống = ${referenceAnnualLeaveDays} ngày`}
                  />
                </Form.Item>
              </div>
            </div>

            <div className="mb-3 rounded-2xl border border-indigo-200 bg-indigo-50/50 p-4 space-y-3">
              <div>
                <h4 className="text-xs font-bold uppercase tracking-wider text-indigo-900">
                  Lương hợp đồng ban đầu (Tùy chọn)
                </h4>
                <p className="text-[11px] text-slate-600 mt-0.5">
                  Mức lương ký kết lúc nhận việc sẽ có hiệu lực ngay từ Ngày bắt đầu làm việc. Các đợt tăng/giảm lương về sau thực hiện qua quy trình đề xuất &amp; phê duyệt tại mục Lương &amp; chế độ.
                </p>
              </div>
              {roleBenchmark && (
                <div className="rounded-xl border border-indigo-200/80 bg-white/85 px-3 py-2 text-xs space-y-1">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-semibold text-slate-800">
                      Mốc tham khảo ({roleBenchmark.roleName || roleBenchmark.roleCode || 'Nhân sự mới'} · {getAllowanceDomainLabel(roleBenchmark.domain || 'ALL')}):
                    </span>
                    {roleBenchmark.referenceBaseSalary != null && (
                      <button
                        type="button"
                        onClick={() => form.setFieldValue('initialBaseSalary', Number(roleBenchmark.referenceBaseSalary))}
                        className="px-2.5 py-1 rounded-lg bg-indigo-100 hover:bg-indigo-200 text-indigo-800 font-semibold text-[11px] transition"
                      >
                        Điền mức chuẩn ({Number(roleBenchmark.referenceBaseSalary).toLocaleString('vi-VN')} đ)
                      </button>
                    )}
                  </div>
                  <div className="flex flex-wrap gap-x-4 gap-y-0.5 text-[11px] text-slate-600">
                    {roleBenchmark.minBaseSalary != null && roleBenchmark.maxBaseSalary != null ? (
                      <span>
                        Khung lương:{' '}
                        <strong className="text-slate-800">
                          {Number(roleBenchmark.minBaseSalary).toLocaleString('vi-VN')} – {Number(roleBenchmark.maxBaseSalary).toLocaleString('vi-VN')} đ
                        </strong>
                      </span>
                    ) : (
                      <span className="italic text-slate-500">Chưa ban hành khung lương tham khảo cho vai trò này (có thể thiết lập tại mục Quy chế / Lương &amp; chế độ)</span>
                    )}
                    {roleBenchmark.monthlyAllowance != null && (
                      <span>
                        Phụ cấp quy chế: <strong className="text-slate-800">{Number(roleBenchmark.monthlyAllowance).toLocaleString('vi-VN')} đ/tháng</strong>
                      </span>
                    )}
                    {roleBenchmark.branchMinimumWage != null && (
                      <span>
                        Sàn tối thiểu vùng: <strong className="text-slate-800">{Number(roleBenchmark.branchMinimumWage).toLocaleString('vi-VN')} đ</strong>
                      </span>
                    )}
                  </div>
                  {(roleBenchmark.decisionReference || roleBenchmark.sourcePolicyTitle) && (
                    <div className="text-[11px] text-slate-500">
                      Căn cứ: {roleBenchmark.decisionReference}
                      {roleBenchmark.sourcePolicyTitle ? ` — ${roleBenchmark.sourcePolicyTitle}` : ''}
                    </div>
                  )}
                </div>
              )}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <Form.Item
                  name="initialBaseSalary"
                  label="Lương hợp đồng ban đầu (VNĐ/tháng)"
                  dependencies={['salaryDecisionReference']}
                  rules={[
                    {
                      validator: (_, value) => {
                        if (!value && salaryDecisionReference?.trim()) {
                          return Promise.reject(new Error('Vui lòng nhập mức lương ban đầu!'));
                        }
                        if (value && roleBenchmark?.branchMinimumWage != null
                            && Number(value) < Number(roleBenchmark.branchMinimumWage)) {
                          return Promise.reject(new Error(
                            `Lương hợp đồng ban đầu không được thấp hơn sàn tối thiểu vùng (${Number(roleBenchmark.branchMinimumWage).toLocaleString('vi-VN')} đ)!`
                          ));
                        }
                        return Promise.resolve();
                      },
                    },
                  ]}
                  className="mb-0"
                >
                  <InputNumber
                    className="w-full"
                    min={1}
                    precision={0}
                    formatter={(value) => (value ? `${value}`.replace(/\B(?=(\d{3})+(?!\d))/g, '.') : '')}
                    parser={(value) => (value || '').replace(/\./g, '')}
                    placeholder={roleBenchmark?.referenceBaseSalary != null
                      ? `Chuẩn tham khảo: ${Number(roleBenchmark.referenceBaseSalary).toLocaleString('vi-VN')}`
                      : 'VD: 15.000.000'}
                  />
                </Form.Item>
                <Form.Item
                  name="salaryDecisionReference"
                  label="Số hợp đồng / Quyết định (tùy chọn)"
                  className="mb-0"
                >
                  <Input placeholder="VD: HDLD-2026-001 (để trống tự gắn theo mã NV)" maxLength={255} />
                </Form.Item>
              </div>
              {initialBaseSalary != null
                && roleBenchmark?.minBaseSalary != null
                && roleBenchmark?.maxBaseSalary != null
                && (roleBenchmark?.branchMinimumWage == null || Number(initialBaseSalary) >= Number(roleBenchmark.branchMinimumWage))
                && (Number(initialBaseSalary) < Number(roleBenchmark.minBaseSalary) || Number(initialBaseSalary) > Number(roleBenchmark.maxBaseSalary)) && (
                <div className="rounded-xl border border-amber-200 bg-amber-50 px-3 py-2 text-[11px] text-amber-800">
                  Mức lương đang nhập nằm ngoài khung tham khảo ({Number(roleBenchmark.minBaseSalary).toLocaleString('vi-VN')} – {Number(roleBenchmark.maxBaseSalary).toLocaleString('vi-VN')} đ) của vai trò; hệ thống vẫn cho phép lưu theo thỏa thuận hợp đồng.
                </div>
              )}
            </div>

            <div className="p-3 bg-emerald-50 rounded-xl border border-emerald-200 text-xs text-emerald-800 space-y-1">
              <div>• <strong>Email công vụ:</strong> Hệ thống tự động cấp phát hòm thư công ty (theo quy tắc tên định danh) và gửi thông tin đăng nhập về email cá nhân.</div>
              <div>• <strong>Mật khẩu mặc định:</strong> <span className="font-mono font-bold text-emerald-900">123456</span> (Bắt buộc đổi sau lần đăng nhập đầu tiên).</div>
            </div>

            <div className="mt-6 pt-4 border-t border-slate-100 flex justify-end gap-3">
              <button
                type="button"
                onClick={() => navigate(listPath)}
                className="px-5 py-2.5 border border-slate-300 rounded-xl text-xs font-semibold text-slate-600 hover:bg-slate-50 transition"
              >
                Hủy bỏ
              </button>
              <button
                type="submit"
                disabled={submitting}
                className="px-6 py-2.5 bg-indigo-600 hover:bg-indigo-500 rounded-xl text-xs font-semibold text-white shadow-md shadow-indigo-500/20 disabled:opacity-50 transition"
              >
                {submitting ? 'Đang tạo nhân viên & cấp email...' : 'Hoàn tất & Tạo tài khoản'}
              </button>
            </div>
          </Form>
        </div>

        {/* Right Column: Face Enrollment */}
        <div className="lg:col-span-5 bg-white p-6 rounded-2xl border border-slate-200 shadow-xs space-y-4">
          <h3 className="text-sm font-bold text-slate-800 pb-3 border-b border-slate-100 uppercase tracking-wider flex items-center justify-between">
            <div className="flex flex-col">
              <span>3. Đăng ký nhận diện (Face ID)</span>
              <span className="text-[11px] font-normal text-slate-500 mt-0.5 normal-case">Tùy chọn - Có thể bổ sung khi nhân sự nhận việc</span>
            </div>
            {extractedFaceData && (
              <span className="text-[11px] text-emerald-600 font-semibold flex items-center gap-1">
                <CheckCircle2 size={13} /> Đã trích xuất
              </span>
            )}
          </h3>

          {/* Mode Switcher */}
          <div className="flex bg-slate-100 p-1 rounded-xl">
            <button
              type="button"
              onClick={() => setEnrollMode('upload')}
              className={`flex-1 py-1.5 rounded-lg text-xs font-bold transition flex items-center justify-center gap-1.5 ${
                enrollMode === 'upload' ? 'bg-white text-indigo-700 shadow-xs' : 'text-slate-600'
              }`}
            >
              <Upload size={14} /> Tải ảnh nét lên
            </button>
            <button
              type="button"
              onClick={() => setEnrollMode('camera')}
              className={`flex-1 py-1.5 rounded-lg text-xs font-bold transition flex items-center justify-center gap-1.5 ${
                enrollMode === 'camera' ? 'bg-white text-indigo-700 shadow-xs' : 'text-slate-600'
              }`}
            >
              <Camera size={14} /> Chụp trực tiếp
            </button>
          </div>

          {/* Upload View */}
          {enrollMode === 'upload' && (
            <div className="space-y-3">
              <label className="border-2 border-dashed border-slate-300 hover:border-indigo-500 rounded-xl p-6 flex flex-col items-center justify-center cursor-pointer transition bg-slate-50/50">
                <Upload size={28} className="text-slate-400 mb-2" />
                <span className="text-xs font-semibold text-slate-700">Bấm vào đây để chọn ảnh thẻ</span>
                <span className="text-[11px] text-slate-400 mt-1">Hỗ trợ JPG, PNG (tối đa 4MB)</span>
                <input
                  type="file"
                  accept="image/*"
                  className="hidden"
                  onChange={(e) => {
                    if (e.target.files?.[0]) handleExtractFromFile(e.target.files[0]);
                  }}
                />
              </label>
            </div>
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
                  className="w-full h-full object-cover mirror-mode"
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
                className="w-full py-2.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs flex items-center justify-center gap-2"
              >
                <Camera size={16} /> Chụp & Trích xuất khuôn mặt
              </button>
            </div>
          )}

          {/* Loading Indicator */}
          {extracting && (
            <div className="p-3 bg-indigo-50 border border-indigo-200 rounded-xl text-xs text-indigo-700 flex items-center justify-center gap-2 animate-pulse">
              <RefreshCw size={14} className="animate-spin" />
              <span>AI đang nhận diện và trích xuất đặc trưng khuôn mặt...</span>
            </div>
          )}

          {/* Preview Cropped Face */}
          {croppedFace && (
            <div className="p-4 bg-slate-50 rounded-xl border border-slate-200 space-y-2">
              <div className="text-xs font-bold text-slate-700 flex items-center justify-between">
                <span>Khuôn mặt đã được AI nhận diện:</span>
                <span className="text-emerald-600 text-[11px] font-mono">
                  {(extractedFaceData?.vector_dim || extractedFaceData?.face_encoding?.length)
                    ? `${extractedFaceData.vector_dim || extractedFaceData.face_encoding.length}-D Vector OK`
                    : 'Vector OK'}
                </span>
              </div>
              <div className="flex items-center gap-4">
                <img
                  src={croppedFace}
                  alt="Cropped Face"
                  className="w-20 h-20 rounded-xl object-cover border-2 border-emerald-500 shadow-sm"
                />
                <div className="text-[11px] text-slate-500 space-y-1">
                  <div>✓ Ảnh rõ nét, trích xuất chính xác.</div>
                  <div>✓ Đã sẵn sàng cho điểm danh tự động.</div>
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
