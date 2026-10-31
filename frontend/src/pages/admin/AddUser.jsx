import React, { useState, useEffect, useRef } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { userApi } from '../../api/userApi';
import { branchApi } from '../../api/branchApi';
import { departmentApi } from '../../api/departmentApi';
import { metadataApi } from '../../api/metadataApi';
import {
  UserPlus,
  Camera,
  Upload,
  CheckCircle2,
  ArrowLeft,
  RefreshCw,
} from 'lucide-react';
import { Form, Input, Select, App, DatePicker } from 'antd';
import { GENDER_OPTIONS, EMPLOYMENT_STATUS_OPTIONS, getDepartmentDomainLabel, getPermissionLabel } from '../../utils/displayLabels';
import { buildPermissionPreview } from '../../utils/permissionPreview';

const PermissionGroup = ({ title, hint, codes, tone }) => (
  <div className={`rounded-xl border p-3 ${tone}`}>
    <div className="text-xs font-semibold">{title}</div>
    <div className="mt-0.5 text-[11px] opacity-80">{hint}</div>
    {codes.length ? (
      <div className="mt-2 flex flex-wrap gap-1.5">
        {codes.map((code) => (
          <span key={code} className="rounded-md bg-white/80 px-2 py-0.5 text-[11px] font-medium" title={getPermissionLabel(code)}>
            {getPermissionLabel(code)}
          </span>
        ))}
      </div>
    ) : <div className="mt-2 text-[11px] italic opacity-70">Không có</div>}
  </div>
);

export const AddUser = () => {
  const { message } = App.useApp();
  const navigate = useNavigate();
  const location = useLocation();
  const { hasPermission } = useAuth();
  const portal = location.pathname.split('/')[1];
  const listPath = portal === 'admin' ? '/' : `/${portal}/users`;
  const compensationPath = portal === 'hr' ? '/hr/compensation' : null;
  const [branches, setBranches] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [jobTitles, setJobTitles] = useState([]);
  const [loadingDepts, setLoadingDepts] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();
  const selectedBranchId = Form.useWatch('branchId', form);
  const selectedJobTitleId = Form.useWatch('jobTitleId', form);
  const employmentStatus = Form.useWatch('employmentStatus', form);

  // Phân tích chức danh được chọn
  const selectedJobTitle = jobTitles.find((item) => item.id === selectedJobTitleId);
  const isDirector = Boolean(
    selectedJobTitle && (
      selectedJobTitle.titleCode === 'DIRECTOR' ||
      selectedJobTitle.titleCode === 'CEO' ||
      selectedJobTitle.level === 3 ||
      (selectedJobTitle.titleName && selectedJobTitle.titleName.toLowerCase().includes('giám đốc'))
    )
  );
  const isFlexibleCheckInEligible = employmentStatus === 'PROBATION' || employmentStatus === 'INTERN';
  const selectedDepartmentId = Form.useWatch('departmentId', form);
  const selectedDepartment = isDirector ? null : departments.find((d) => d.id === selectedDepartmentId);
  const permissionPreview = selectedJobTitle ? buildPermissionPreview(selectedJobTitle, selectedDepartment) : null;

  // Khi chọn Giám đốc: Tự động gỡ phòng ban và gán null
  useEffect(() => {
    if (isDirector) {
      form.setFieldsValue({ departmentId: undefined });
    }
  }, [isDirector, form]);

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
      let depts = [];
      if (branchId) {
        const res = await departmentApi.getAllDepartments(true, branchId);
        depts = Array.isArray(res) ? res : (res?.data || []);
      }
      // Nếu chi nhánh chưa có phòng ban riêng hoặc chưa chọn chi nhánh, fallback tải toàn bộ phòng ban
      if (!depts || depts.length === 0) {
        const allDepts = await departmentApi.getAllDepartments(true);
        const list = Array.isArray(allDepts) ? allDepts : (allDepts?.data || []);
        depts = branchId ? list.filter((d) => d.branchId === branchId || d.branch?.id === branchId) : list;
        if (depts.length === 0 && !branchId) {
          depts = list;
        }
      }
      setDepartments(depts || []);
      if (isDirector) {
        form.setFieldsValue({ departmentId: undefined });
      } else if (depts && depts.length > 0) {
        const currentDeptId = form.getFieldValue('departmentId');
        if (!currentDeptId || !depts.some((d) => d.id === currentDeptId)) {
          form.setFieldsValue({ departmentId: depts[0].id });
        }
      } else {
        form.setFieldsValue({ departmentId: undefined });
      }
    } catch (err) {
      console.error('Lỗi tải phòng ban theo chi nhánh:', err);
      try {
        const fallbackDepts = await departmentApi.getAllDepartments(true);
        const list = Array.isArray(fallbackDepts) ? fallbackDepts : (fallbackDepts?.data || []);
        setDepartments(list || []);
      } catch {
        setDepartments([]);
      }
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
      if (activeList.length > 0 && !form.getFieldValue('jobTitleId')) {
        form.setFieldsValue({ jobTitleId: activeList[0].id });
      }
    } catch (err) {
      console.error('Lỗi tải chức danh:', err);
    }
  };

  const fetchBranches = async () => {
    try {
      const bList = await branchApi.getAllBranches(true);
      const list = Array.isArray(bList) ? bList : (bList?.data || []);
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
  const handleExtractFromFile = async (file) => {
    const reader = new FileReader();
    reader.onload = async (e) => {
      const base64 = e.target.result;
      setPreviewImage(base64);

      setExtracting(true);
      try {
        const formData = new FormData();
        formData.append('image', file);
        const res = await userApi.extractFace(formData);

        // res: { face_encoding: [...], cropped_face: "data:image/jpeg;base64,..." }
        setExtractedFaceData(res);
        if (res.cropped_face) {
          setCroppedFace(res.cropped_face);
        }
        message.success('Trích xuất đặc trưng khuôn mặt 128-D thành công!');
      } catch {
        message.error('Không tìm thấy khuôn mặt hợp lệ trong ảnh. Vui lòng chọn ảnh rõ mặt và thử lại.');
        setExtractedFaceData(null);
        setCroppedFace(null);
      } finally {
        setExtracting(false);
      }
    };
    reader.readAsDataURL(file);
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
      const file = new File([blob], 'enroll_capture.jpg', { type: 'image/jpeg' });
      setExtracting(true);
      try {
        const formData = new FormData();
        formData.append('image', file);
        const res = await userApi.extractFace(formData);
        setExtractedFaceData(res);
        if (res.cropped_face) {
          setCroppedFace(res.cropped_face);
        }
        message.success('Trích xuất đặc trưng khuôn mặt 128-D thành công!');
      } catch {
        message.error('Không tìm thấy khuôn mặt hợp lệ. Vui lòng chụp lại trong điều kiện đủ sáng.');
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
      const selectedJobTitleObj = jobTitles.find((item) => item.id === values.jobTitleId);
      const isDirectorUser = Boolean(
        selectedJobTitleObj && (
          selectedJobTitleObj.titleCode === 'DIRECTOR' ||
          selectedJobTitleObj.titleCode === 'CEO' ||
          selectedJobTitleObj.level === 3 ||
          (selectedJobTitleObj.titleName && selectedJobTitleObj.titleName.toLowerCase().includes('giám đốc'))
        )
      );
      const selectedDept = isDirectorUser ? null : departments.find((d) => d.id === values.departmentId);

      const payload = {
        fullName: values.fullName?.trim(),
        citizenId: values.citizenId?.trim() || null,
        dateOfBirth: values.dateOfBirth ? values.dateOfBirth.format('YYYY-MM-DD') : null,
        gender: values.gender || null,
        phoneNumber: values.phoneNumber?.trim() || null,
        personalEmail: values.personalEmail?.trim()?.toLowerCase() || null,
        startDate: values.startDate ? values.startDate.format('YYYY-MM-DD') : null,
        employmentStatus: values.employmentStatus || 'ACTIVE',
        department: isDirectorUser ? null : (selectedDept ? selectedDept.departmentName : null),
        departmentEntity: isDirectorUser ? null : (values.departmentId ? { id: values.departmentId } : null),
        jobTitleEntity: selectedJobTitleObj ? { id: selectedJobTitleObj.id } : null,
        branch: values.branchId ? { id: values.branchId } : null,
        avatarBase64: previewImage || null,
      };

      const createdUser = await userApi.createUser(payload);
      if (createdUser?.id && compensationPath && (hasPermission('contract:salary_read') || hasPermission('contract:salary_propose') || hasPermission('insurance:enrollment_manage') || hasPermission('salary:change_approve'))) {
        message.success('Đã tạo tài khoản và tự động cấp email công vụ. Tiếp tục thiết lập lương và chế độ.');
        navigate(compensationPath, {
          state: {
            employee: { id: createdUser.id, fullName: createdUser.fullName || payload.fullName },
            onboarding: true,
            jobTitleId: selectedJobTitle?.id,
          },
        });
      } else {
        message.success('Đã tạo tài khoản và tự động cấp email công vụ. Thông tin đăng nhập đã được gửi về email cá nhân.');
        navigate(listPath);
      }
    } catch (err) {
      const errorMsg = err?.response?.data?.message || 'Không thể tạo nhân viên. Vui lòng kiểm tra thông tin và thử lại.';
      message.error(errorMsg);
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
            initialValues={{ employmentStatus: 'ACTIVE', gender: 'MALE' }}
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
                  onDropdownVisibleChange={(open) => {
                    if (open && branches.length === 0) fetchBranches();
                  }}
                  options={branches.map((b) => ({
                    value: b.id,
                    label: b.branchName || b.name,
                  }))}
                />
              </Form.Item>

              <Form.Item
                name="jobTitleId"
                label="Chức danh"
                rules={[{ required: true, message: 'Vui lòng chọn chức danh!' }]}
              >
                <Select
                  placeholder="Chọn chức danh"
                  showSearch
                  optionFilterProp="label"
                  loading={jobTitles.length === 0}
                  onDropdownVisibleChange={(open) => {
                    if (open && jobTitles.length === 0) fetchJobTitles();
                  }}
                  options={jobTitles.map((item) => ({
                    value: item.id,
                    label: item.titleName || item.name || item.titleCode,
                  }))}
                />
              </Form.Item>
            </div>

            {/* Phân cấp tiếp theo: Phòng ban (ràng buộc theo chức danh) & Loại hợp đồng */}
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Form.Item
                name="departmentId"
                label="Phòng ban trực thuộc"
                rules={
                  isDirector
                    ? []
                    : [{ required: true, message: 'Vui lòng chọn phòng ban của chi nhánh!' }]
                }
                extra={
                  isDirector ? (
                    <span className="text-indigo-600 font-medium text-xs">
                      * Chức danh Giám đốc thuộc Ban Lãnh đạo cao nhất đơn vị, quản lý Trưởng phòng, không trực thuộc phòng ban nào.
                    </span>
                  ) : (
                    <span className="text-slate-500 text-xs">
                      * Bắt buộc thuộc một phòng ban của chi nhánh đã chọn.
                    </span>
                  )
                }
              >
                <Select
                  disabled={isDirector}
                  placeholder={
                    isDirector
                      ? '(Không áp dụng - Ban Lãnh đạo)'
                      : loadingDepts
                      ? 'Đang tải phòng ban...'
                      : 'Chọn phòng ban của chi nhánh'
                  }
                  loading={loadingDepts}
                  showSearch
                  optionFilterProp="label"
                  onDropdownVisibleChange={(open) => {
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

            {permissionPreview && (
              <div className="mb-4 space-y-2 rounded-2xl border border-slate-200 bg-slate-50 p-3">
                <div className="text-xs font-bold text-slate-800">
                  Xem trước quyền hạn
                  {selectedDepartment?.domain && (
                    <span className="ml-2 font-normal text-slate-500">
                      Miền nhiệm vụ: {getDepartmentDomainLabel(selectedDepartment.domain)}
                    </span>
                  )}
                </div>
                <PermissionGroup
                  title="Lớp 1 – Quyền lợi cá nhân (mọi nhân sự đều có)"
                  hint="Chỉ xem và thao tác trên dữ liệu của chính mình, áp dụng cho mọi miền nghiệp vụ."
                  codes={permissionPreview.selfService}
                  tone="border-emerald-200 bg-emerald-50 text-emerald-900"
                />
                <PermissionGroup
                  title="Lớp 2a – Quyền quản lý theo cấp bậc"
                  hint="Trưởng phòng trở lên mới được xem lịch ca và duyệt đơn trong phạm vi quản lý."
                  codes={permissionPreview.management}
                  tone="border-indigo-200 bg-indigo-50 text-indigo-900"
                />
                <PermissionGroup
                  title="Lớp 2b – Quyền chuyên môn theo miền phòng ban"
                  hint="Cố định theo miền nhiệm vụ của phòng ban; phòng khác không có."
                  codes={permissionPreview.domain}
                  tone="border-amber-200 bg-amber-50 text-amber-900"
                />
                <div className="text-[11px] text-slate-500">Quyền hiệu lực thực tế do hệ thống cấp khi tạo tài khoản.</div>
              </div>
            )}

            <Form.Item
              name="startDate"
              label="Ngày bắt đầu làm việc"
              rules={[{ required: true, message: 'Vui lòng chọn ngày bắt đầu làm việc!' }]}
            >
              <DatePicker className="w-full" format="DD/MM/YYYY" placeholder="Chọn ngày vào làm" />
            </Form.Item>

            <div className="p-3 bg-emerald-50 rounded-xl border border-emerald-200 text-xs text-emerald-800 space-y-1">
              <div>• <strong>Email công vụ:</strong> Hệ thống tự động cấp phát hòm thư công ty (theo quy tắc tên định danh) và gửi thông tin đăng nhập về email cá nhân.</div>
              <div>• <strong>Mật khẩu mặc định:</strong> <span className="font-mono font-bold text-emerald-900">123456</span> (Bắt buộc đổi sau lần đăng nhập đầu tiên).</div>
            </div>

            <div className="p-3 bg-indigo-50 rounded-xl border border-indigo-100 text-xs text-indigo-800 mt-2">
              Lương theo hợp đồng, phụ cấp chức danh và bảo hiểm được quản lý theo quyết định và chính sách có hiệu lực. Không nhập các khoản này khi tạo tài khoản.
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
              <span>AI đang nhận diện và trích xuất vector 128 chiều...</span>
            </div>
          )}

          {/* Preview Cropped Face */}
          {croppedFace && (
            <div className="p-4 bg-slate-50 rounded-xl border border-slate-200 space-y-2">
              <div className="text-xs font-bold text-slate-700 flex items-center justify-between">
                <span>Khuôn mặt đã được AI nhận diện:</span>
                <span className="text-emerald-600 text-[11px] font-mono">128-D Vector OK</span>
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
