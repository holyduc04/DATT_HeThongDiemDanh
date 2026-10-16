import React, { useState, useEffect, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { userApi } from '../../api/userApi';
import { shiftApi } from '../../api/shiftApi';
import { branchApi } from '../../api/branchApi';
import { metadataApi } from '../../api/metadataApi';
import {
  UserPlus,
  Camera,
  Upload,
  CheckCircle2,
  ArrowLeft,
  RefreshCw,
} from 'lucide-react';
import { Form, Input, Select, InputNumber, App } from 'antd';

export const AddUser = () => {
  const { message } = App.useApp();
  const navigate = useNavigate();
  const [shifts, setShifts] = useState([]);
  const [branches, setBranches] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [jobTitles, setJobTitles] = useState([]);
  const [loadingDepts, setLoadingDepts] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();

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
    if (!branchId) {
      setDepartments([]);
      return;
    }
    setLoadingDepts(true);
    try {
      const depts = await branchApi.getBranchDepartments(branchId);
      setDepartments(depts || []);
      if (depts && depts.length > 0) {
        form.setFieldsValue({ departmentId: depts[0].id });
      } else {
        form.setFieldsValue({ departmentId: null });
      }
    } catch (err) {
      console.error('Lỗi tải phòng ban theo chi nhánh:', err);
    } finally {
      setLoadingDepts(false);
    }
  };

  useEffect(() => {
    shiftApi.getAllShifts().then((res) => setShifts(res || []));
    metadataApi.getAllJobTitles(true).then((res) => setJobTitles(res || []));
    branchApi.getAllBranches(true).then((bList) => {
      setBranches(bList || []);
      if (bList && bList.length > 0) {
        form.setFieldsValue({ branchId: bList[0].id });
        loadBranchDepartments(bList[0].id);
      }
    });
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
      } catch (err) {
        message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không tìm thấy khuôn mặt hợp lệ trong ảnh!');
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
      } catch (err) {
        message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không tìm thấy khuôn mặt!');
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
      const selectedDept = departments.find((d) => d.id === values.departmentId);
      const selectedJobTitle = jobTitles.find((item) => item.id === values.jobTitleId);
      // OpenAPI `User` không đánh dấu required field nào; vai trò hệ thống và chức danh
      // là dữ liệu kỹ thuật nên không gửi từ form nhân sự (xem IL-010).
      const payload = {
        fullName: values.fullName?.trim(),
        email: values.email?.trim()?.toLowerCase(),
        department: selectedDept ? selectedDept.departmentName : null,
        departmentEntity: values.departmentId ? { id: values.departmentId } : null,
        jobTitleEntity: selectedJobTitle ? { id: selectedJobTitle.id } : null,
        branch: values.branchId ? { id: values.branchId } : null,
        baseSalary: values.baseSalary,
        responsibilityAllowance: values.responsibilityAllowance || 0,
        otherAllowance: values.otherAllowance || 0,
        insuranceSalary: values.insuranceSalary || values.baseSalary || 0,
        shift: values.shiftId ? { id: values.shiftId } : null,
        avatarBase64: previewImage || null,
      };

      await userApi.createUser(payload);
      message.success('Thêm mới nhân viên thành công!');
      navigate('/admin/users');
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không thể tạo nhân viên. Vui lòng kiểm tra lại!');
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
            onClick={() => navigate('/admin/users')}
            className="inline-flex items-center gap-1 text-xs font-semibold text-slate-500 hover:text-slate-800 mb-1"
          >
            <ArrowLeft size={14} /> Quay lại danh sách
          </button>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <UserPlus className="text-indigo-600" size={22} />
            <span>Thêm Mới Nhân Viên & Đăng Ký Khuôn Mặt</span>
          </h2>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Left Column: Form Info */}
        <div className="lg:col-span-7 bg-white p-6 rounded-2xl border border-slate-200 shadow-xs">
          <h3 className="text-sm font-bold text-slate-800 pb-3 mb-4 border-b border-slate-100 uppercase tracking-wider">
            1. Thông tin cá nhân & Hợp đồng
          </h3>

          <Form form={form} layout="vertical" onFinish={handleFormSubmit}>
            <Form.Item
              name="fullName"
              label="Họ và tên nhân viên"
              rules={[{ required: true, message: 'Vui lòng nhập họ và tên!' }]}
            >
              <Input placeholder="Ví dụ: Nguyễn Văn A" />
            </Form.Item>

            <Form.Item
              name="email"
              label="Email đăng nhập"
              rules={[{ required: true, type: 'email', message: 'Vui lòng nhập email hợp lệ!' }]}
            >
              <Input placeholder="nguyenvana@company.com" />
            </Form.Item>

            <div className="grid grid-cols-2 gap-4">
              <Form.Item
                name="branchId"
                label="Chi nhánh làm việc"
                rules={[{ required: true, message: 'Vui lòng chọn chi nhánh!' }]}
              >
                <Select
                  placeholder="Chọn chi nhánh"
                  onChange={(val) => loadBranchDepartments(val)}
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
                label="Phòng ban trực thuộc"
                rules={[{ required: true, message: 'Vui lòng chọn phòng ban!' }]}
              >
                <Select
                  placeholder={loadingDepts ? 'Đang tải phòng ban...' : 'Chọn phòng ban'}
                  loading={loadingDepts}
                >
                  {departments.map((d) => (
                    <Select.Option key={d.id} value={d.id}>
                      {d.departmentName}
                    </Select.Option>
                  ))}
                </Select>
              </Form.Item>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <Form.Item
                name="jobTitleId"
                label="Chức vụ"
                rules={[{ required: true, message: 'Vui lòng chọn chức vụ!' }]}
              >
                <Select placeholder="Chọn chức vụ" loading={jobTitles.length === 0}>
                  {jobTitles.map((item) => (
                    <Select.Option key={item.id} value={item.id}>
                      {item.titleName}
                    </Select.Option>
                  ))}
                </Select>
              </Form.Item>
              <Form.Item
                name="shiftId"
                label="Ca làm việc ban đầu (Tùy chọn - Trưởng phòng sẽ xếp tuần Onboarding)"
                rules={[{ required: false }]}
              >
                <Select placeholder="Để trống để Trưởng phòng xếp ca Onboarding" allowClear>
                  {shifts.map((s) => (
                    <Select.Option key={s.id} value={s.id}>
                      {s.shiftName} ({s.startTime}-{s.endTime})
                    </Select.Option>
                  ))}
                </Select>
              </Form.Item>

              <Form.Item
                name="baseSalary"
                label="Lương cơ bản (VNĐ)"
                initialValue={10000000}
                rules={[{ required: true, message: 'Vui lòng nhập lương cơ bản!' }]}
              >
                <InputNumber
                  className="w-full"
                  formatter={(val) => `${val}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}
                  parser={(val) => val.replace(/\$\s?|(,*)/g, '')}
                />
              </Form.Item>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
              <Form.Item
                name="responsibilityAllowance"
                label="Phụ cấp trách nhiệm (VNĐ)"
                initialValue={0}
              >
                <InputNumber
                  className="w-full"
                  formatter={(val) => `${val}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}
                  parser={(val) => val.replace(/\$\s?|(,*)/g, '')}
                />
              </Form.Item>

              <Form.Item
                name="otherAllowance"
                label="Phụ cấp khác (VNĐ)"
                initialValue={0}
              >
                <InputNumber
                  className="w-full"
                  formatter={(val) => `${val}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}
                  parser={(val) => val.replace(/\$\s?|(,*)/g, '')}
                />
              </Form.Item>

              <Form.Item
                name="insuranceSalary"
                label="Lương đóng BHXH (VNĐ)"
                initialValue={5000000}
              >
                <InputNumber
                  className="w-full"
                  formatter={(val) => `${val}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}
                  parser={(val) => val.replace(/\$\s?|(,*)/g, '')}
                />
              </Form.Item>
            </div>

            <div className="p-3 bg-slate-50 rounded-xl border border-slate-200 text-xs text-slate-500 space-y-1">
              <div>• Mật khẩu ban đầu mặc định: <strong className="font-mono text-slate-700">123456</strong></div>
              <div>• Hệ thống sẽ tự động gửi email chào mừng kèm link kích hoạt và ép đổi mật khẩu lần đầu.</div>
            </div>

            <div className="mt-6 pt-4 border-t border-slate-100 flex justify-end gap-3">
              <button
                type="button"
                onClick={() => navigate('/admin/users')}
                className="px-5 py-2.5 border border-slate-300 rounded-xl text-xs font-semibold text-slate-600 hover:bg-slate-50 transition"
              >
                Hủy bỏ
              </button>
              <button
                type="submit"
                disabled={submitting}
                className="px-6 py-2.5 bg-indigo-600 hover:bg-indigo-500 rounded-xl text-xs font-semibold text-white shadow-md shadow-indigo-500/20 disabled:opacity-50 transition"
              >
                {submitting ? 'Đang tạo nhân viên...' : 'Hoàn tất & Tạo tài khoản'}
              </button>
            </div>
          </Form>
        </div>

        {/* Right Column: Face Enrollment */}
        <div className="lg:col-span-5 bg-white p-6 rounded-2xl border border-slate-200 shadow-xs space-y-4">
          <h3 className="text-sm font-bold text-slate-800 pb-3 border-b border-slate-100 uppercase tracking-wider flex items-center justify-between">
            <span>2. Đăng ký nhận diện khuôn mặt (Face ID)</span>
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
