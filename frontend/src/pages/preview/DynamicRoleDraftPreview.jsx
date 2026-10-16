import React, { useState, useMemo } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import {
  Crown,
  Shield,
  Users,
  BadgeDollarSign,
  Briefcase,
  Layers,
  UserCheck,
  CheckCircle2,
  XCircle,
  Eye,
  Lock,
  ArrowRight,
  ExternalLink,
  Laptop,
  Activity,
  Calendar,
  Clock,
  Sparkles,
  Search,
  Sliders,
  ShieldAlert,
  Building2,
  Network,
  CalendarCheck,
  CalendarX,
  FileText,
  RotateCcw,
  Check,
  KeyRound,
  Download,
  AlertTriangle,
  History,
  Camera,
  LogOut,
  ChevronRight,
  Info,
} from 'lucide-react';
import { Modal, Tag, Tooltip, Switch, notification } from 'antd';

// DỮ LIỆU ĐẶC TẢ 7 VAI TRÒ CHUẨN MA TRẬN V6.0 (docs/presentation/rbac-presentation-matrix.md)
const ROLES_SPEC = [
  {
    id: 'ROLE_SUPER_ADMIN',
    name: 'Quản trị viên Nền tảng SaaS',
    shortName: 'Super Admin',
    tagText: 'SaaS Platform Admin',
    icon: Crown,
    badgeColor: 'bg-purple-100 text-purple-700 border-purple-200',
    primaryColor: 'purple',
    portalTitle: 'Cổng Quản Trị Nền Tảng SaaS',
    scope: 'Sàn SaaS Đa Doanh nghiệp (tenant_id = NULL)',
    sodRule: 'Cách ly 100% khỏi dữ liệu doanh nghiệp; không xem hồ sơ nhân sự, bảng lương khách hàng.',
    allowedScreens: ['tenants', 'system-monitoring', 'audit-logs'],
    forbiddenScreens: ['dashboard', 'users', 'branches', 'departments', 'schedules', 'shifts', 'attendance', 'leaves', 'payroll', 'metadata'],
    permissionsCount: 5,
    keyPermissions: ['platform:tenant_manage', 'platform:monitoring', 'platform:config', 'platform:break_glass', 'audit:read_platform'],
  },
  {
    id: 'ROLE_ADMIN',
    name: 'Quản trị viên IT & Kỹ thuật Doanh nghiệp',
    shortName: 'IT Admin',
    tagText: 'Tenant IT Admin',
    icon: Shield,
    badgeColor: 'bg-blue-100 text-blue-700 border-blue-200',
    primaryColor: 'blue',
    portalTitle: 'Cổng Quản Trị Hệ Thống IT',
    scope: 'Toàn Doanh nghiệp (tenant_id)',
    sodRule: 'BỊ CHẶN 100% KHỎI BẢNG LƯƠNG (payroll:*). Không làm việc hành chính, không tạo nhân sự mới.',
    allowedScreens: ['dashboard', 'users', 'branches', 'departments', 'shifts', 'attendance', 'audit-logs', 'metadata'],
    forbiddenScreens: ['tenants', 'system-monitoring', 'schedules', 'leaves', 'payroll'],
    permissionsCount: 22,
    keyPermissions: ['system:config', 'role:assign', 'bank:config', 'audit:read_tenant', 'org:write', 'shift:write', 'user:read_core', 'attendance:read'],
  },
  {
    id: 'ROLE_HR_OFFICER',
    name: 'Chuyên viên Nhân sự & Tuyển dụng',
    shortName: 'HR Officer',
    tagText: 'HR Specialist',
    icon: Users,
    badgeColor: 'bg-teal-100 text-teal-700 border-teal-200',
    primaryColor: 'teal',
    portalTitle: 'Cổng Nghiệp Vụ Nhân Sự',
    scope: 'Toàn Doanh nghiệp (tenant_id)',
    sodRule: 'Toàn quyền Onboarding, Face ID, Ca kíp & Phép. BỊ CHẶN 100% KHỎI TÍNH LƯƠNG & XEM LƯƠNG.',
    allowedScreens: ['dashboard', 'users', 'branches', 'departments', 'schedules', 'shifts', 'attendance', 'leaves'],
    forbiddenScreens: ['tenants', 'system-monitoring', 'payroll', 'audit-logs', 'metadata'],
    permissionsCount: 28,
    keyPermissions: ['user:create', 'user:update', 'face:manage', 'schedule:assign', 'leave:approve', 'timesheet:lock_company', 'timesheet:unlock'],
  },
  {
    id: 'ROLE_PAYROLL_OFFICER',
    name: 'Kế toán Tiền lương & Phúc lợi (C&B)',
    shortName: 'Kế toán Lương (Maker)',
    tagText: 'Payroll Specialist (Maker)',
    icon: BadgeDollarSign,
    badgeColor: 'bg-emerald-100 text-emerald-700 border-emerald-200',
    primaryColor: 'emerald',
    portalTitle: 'Cổng Nghiệp Vụ Tiền Lương & C&B',
    scope: 'Toàn Doanh nghiệp (tenant_id)',
    sodRule: 'MAKER TÍNH LƯƠNG & NỘP UNC. Không có quyền Ký số PKI RSA (Approver), không cấu hình IT, không thêm nhân sự.',
    allowedScreens: ['users', 'attendance', 'leaves', 'payroll'],
    forbiddenScreens: ['tenants', 'system-monitoring', 'dashboard', 'branches', 'departments', 'schedules', 'shifts', 'audit-logs', 'metadata'],
    permissionsCount: 16,
    keyPermissions: ['payroll:calculate', 'payroll:read_all', 'payroll:export_unc', 'payroll:confirm_paid', 'user:read_financial', 'leave:read'],
  },
  {
    id: 'ROLE_EXECUTIVE',
    name: 'Ban Giám Đốc / CEO / Đại diện Pháp luật',
    shortName: 'Giám Đốc (Checker/Approver)',
    tagText: 'Executive / Approver',
    icon: Briefcase,
    badgeColor: 'bg-amber-100 text-amber-700 border-amber-200',
    primaryColor: 'amber',
    portalTitle: 'Cổng Điều Hành Ban Lãnh Đạo',
    scope: 'Toàn Doanh nghiệp (tenant_id)',
    sodRule: 'CHECKER & APPROVER: Thẩm tra số liệu & Ký số PKI RSA 2048 niêm phong lệnh chi. Cấm tự tính lương (Maker != Checker).',
    allowedScreens: ['dashboard', 'users', 'attendance', 'leaves', 'payroll', 'audit-logs'],
    forbiddenScreens: ['tenants', 'system-monitoring', 'branches', 'departments', 'schedules', 'shifts', 'metadata'],
    permissionsCount: 20,
    keyPermissions: ['payroll:approve', 'payroll:sign_lock', 'payroll:reopen', 'payroll:reject', 'user:read_financial', 'leave:approve', 'audit:read_tenant'],
  },
  {
    id: 'ROLE_LINE_MANAGER',
    name: 'Quản lý Đơn vị / Trưởng phòng ban',
    shortName: 'Trưởng phòng ban',
    tagText: 'Line Manager',
    icon: Layers,
    badgeColor: 'bg-indigo-100 text-indigo-700 border-indigo-200',
    primaryColor: 'indigo',
    portalTitle: 'Cổng Quản Lý Đơn Vị Phòng Ban',
    scope: 'Phòng ban phụ trách (department_id)',
    sodRule: 'Quản lý nhân sự, ca kíp và duyệt phép cấp phòng. CẤM TỰ DUYỆT ĐƠN CỦA CHÍNH MÌNH. Bị chặn xem lương công ty.',
    allowedScreens: ['dashboard', 'users', 'schedules', 'attendance', 'leaves'],
    forbiddenScreens: ['tenants', 'system-monitoring', 'branches', 'departments', 'shifts', 'payroll', 'audit-logs', 'metadata'],
    permissionsCount: 18,
    keyPermissions: ['schedule:assign', 'timesheet:confirm_dept', 'leave:approve', 'attendance:read', 'user:read_core'],
  },
  {
    id: 'ROLE_EMPLOYEE',
    name: 'Nhân viên Tiêu chuẩn (Cổng Tự Phục Vụ)',
    shortName: 'Nhân viên (ESS)',
    tagText: 'Standard Employee',
    icon: UserCheck,
    badgeColor: 'bg-slate-100 text-slate-700 border-slate-200',
    primaryColor: 'slate',
    portalTitle: 'Cổng Nhân Viên Tự Phục Vụ (ESS)',
    scope: 'Cá nhân (auth.user_id)',
    sodRule: 'Chấm công Face ID + GPS, xem lịch ca, nộp đơn, xem phiếu lương. Khóa đổi STK ngân hàng 3 ngày trước chốt lương.',
    allowedScreens: ['employee-portal'],
    forbiddenScreens: ['tenants', 'system-monitoring', 'dashboard', 'users', 'branches', 'departments', 'schedules', 'shifts', 'attendance', 'leaves', 'payroll', 'audit-logs', 'metadata'],
    permissionsCount: 12,
    keyPermissions: ['attendance:checkin', 'attendance:read_own', 'leave:submit_own', 'payroll:read_own', 'user:update_bank_own', 'face:register_own'],
  },
];

// DANH MỤC 11 MÀN HÌNH QUẢN TRỊ TRONG HỆ THỐNG
const SCREENS_CATALOG = [
  { id: 'tenants', name: 'Quản trị Doanh nghiệp (Tenants)', route: '/admin/tenants', reqPerm: 'platform:tenant_manage', group: 'NỀN TẢNG SAAS' },
  { id: 'system-monitoring', name: 'Giám sát & Sức khỏe Hệ thống', route: '/admin/system-monitoring', reqPerm: 'platform:monitoring', group: 'NỀN TẢNG SAAS' },
  { id: 'dashboard', name: 'Dashboard Tổng quan', route: '/admin/dashboard', reqPerm: 'report:executive | report:department', group: 'TỔNG QUAN' },
  { id: 'users', name: 'Hồ sơ Nhân sự', route: '/admin/users', reqPerm: 'user:read_core', group: 'NHÂN SỰ' },
  { id: 'branches', name: 'Chi nhánh & Geofence GPS', route: '/admin/branches', reqPerm: 'org:write', group: 'NHÂN SỰ' },
  { id: 'departments', name: 'Cơ cấu Phòng ban', route: '/admin/departments', reqPerm: 'org:write', group: 'NHÂN SỰ' },
  { id: 'schedules', name: 'Phân ca Làm việc', route: '/admin/schedules', reqPerm: 'schedule:assign', group: 'CA KÍP' },
  { id: 'shifts', name: 'Danh mục Ca làm việc', route: '/admin/shifts', reqPerm: 'shift:write', group: 'CA KÍP' },
  { id: 'attendance', name: 'Bảng Chấm công Vận hành', route: '/admin/attendance', reqPerm: 'attendance:read', group: 'CHẤM CÔNG' },
  { id: 'leaves', name: 'Đơn từ & Phê duyệt', route: '/admin/leaves', reqPerm: 'leave:read', group: 'CHẤM CÔNG' },
  { id: 'payroll', name: 'Quản lý Bảng lương (SoD)', route: '/admin/payroll', reqPerm: 'payroll:calculate | payroll:approve', group: 'TIỀN LƯƠNG' },
  { id: 'audit-logs', name: 'Nhật ký Kiểm toán Bất biến', route: '/admin/audit-logs', reqPerm: 'audit:read_tenant | audit:read_platform', group: 'HỆ THỐNG' },
  { id: 'metadata', name: 'Cấu hình Tham số Kỹ thuật', route: '/admin/metadata', reqPerm: 'system:config | role:assign', group: 'HỆ THỐNG' },
];

export const DynamicRoleDraftPreview = () => {
  const navigate = useNavigate();
  const [selectedRoleId, setSelectedRoleId] = useState('ROLE_ADMIN');
  const [activeScreenTab, setActiveScreenTab] = useState('overview');
  const [stressScrollActive, setStressScrollActive] = useState(false);
  const [payrollState, setPayrollState] = useState('CALCULATED'); // DRAFT, CALCULATED, APPROVED, SIGNED_LOCKED, EXPORTED, PAID
  const [pkiModalVisible, setPkiModalVisible] = useState(false);

  const selectedRole = useMemo(() => {
    return ROLES_SPEC.find((r) => r.id === selectedRoleId) || ROLES_SPEC[1];
  }, [selectedRoleId]);

  const hasScreenAccess = (screenId) => {
    return selectedRole.allowedScreens.includes(screenId);
  };

  return (
    <div className="min-h-screen bg-slate-900 text-slate-100 flex flex-col font-sans selection:bg-indigo-500 selection:text-white">
      {/* 1. TOP GLOBAL CONTROL BAR: BỘ ĐIỀU KHIỂN & CHỌN VAI TRÒ DRAFT */}
      <header className="bg-slate-950 border-b border-slate-800 shrink-0 sticky top-0 z-50 px-4 py-3 shadow-lg">
        <div className="max-w-7xl mx-auto flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 rounded-xl bg-gradient-to-tr from-indigo-600 to-violet-500 flex items-center justify-center font-bold text-white shadow-md shadow-indigo-500/20">
              <Sparkles size={20} />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <span className="font-bold text-base text-white tracking-tight">Enterprise RBAC Dynamic Draft Preview</span>
                <span className="text-[10px] font-mono uppercase bg-indigo-500/20 text-indigo-300 px-2 py-0.5 rounded-full border border-indigo-500/30 font-semibold">
                  Matrix v6.0
                </span>
              </div>
              <p className="text-xs text-slate-400">
                Bản Draft Động UI/UX theo Ma trận Phân quyền & Phân tách Trách nhiệm (SoD)
              </p>
            </div>
          </div>

          <div className="flex items-center gap-3 self-end md:self-auto">
            <button
              onClick={() => navigate('/login')}
              className="px-3 py-1.5 bg-slate-800 hover:bg-slate-700 text-slate-200 text-xs font-semibold rounded-lg border border-slate-700 transition flex items-center gap-1.5"
            >
              <span>Về Trang Đăng Nhập Thật</span>
              <ExternalLink size={14} />
            </button>
          </div>
        </div>

        {/* ROLE SWITCHER PILLS (7 VAI TRÒ CHUYÊN MÔN HÓA) */}
        <div className="max-w-7xl mx-auto mt-3 pt-3 border-t border-slate-800/80 overflow-x-auto pb-1 flex items-center gap-2 scrollbar-thin">
          <span className="text-xs font-semibold text-slate-400 whitespace-nowrap uppercase tracking-wider pr-1">
            Chọn Vai Trò Xem Thử:
          </span>
          {ROLES_SPEC.map((roleItem) => {
            const Icon = roleItem.icon;
            const isSelected = roleItem.id === selectedRoleId;
            return (
              <button
                key={roleItem.id}
                onClick={() => {
                  setSelectedRoleId(roleItem.id);
                  if (roleItem.id === 'ROLE_EMPLOYEE') {
                    setActiveScreenTab('employee-portal');
                  } else if (roleItem.id === 'ROLE_SUPER_ADMIN') {
                    setActiveScreenTab('tenants');
                  } else if (roleItem.id === 'ROLE_PAYROLL_OFFICER') {
                    setActiveScreenTab('payroll');
                  } else {
                    setActiveScreenTab('overview');
                  }
                }}
                className={`flex items-center gap-2 px-3 py-1.5 rounded-xl text-xs font-medium whitespace-nowrap transition-all border ${
                  isSelected
                    ? 'bg-indigo-600 text-white border-indigo-400 shadow-md shadow-indigo-600/30 scale-102 font-semibold'
                    : 'bg-slate-800/80 text-slate-300 border-slate-700/80 hover:bg-slate-800 hover:text-white'
                }`}
              >
                <Icon size={14} className={isSelected ? 'text-white' : 'text-slate-400'} />
                <span>{roleItem.shortName}</span>
              </button>
            );
          })}
        </div>
      </header>

      {/* 2. MAIN WORKSPACE CONTAINER */}
      <main className="flex-1 max-w-7xl w-full mx-auto p-4 sm:p-6 space-y-6">
        {/* KHỐI 1: ROLE DOSSIER & SOD AUDIT SUMMARY */}
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
          <div className="lg:col-span-8 bg-slate-800/90 border border-slate-700/70 rounded-2xl p-5 shadow-sm space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-slate-700/60">
              <div className="flex items-center gap-3">
                <div className="p-2.5 rounded-xl bg-slate-700/80 text-indigo-400">
                  {React.createElement(selectedRole.icon, { size: 24 })}
                </div>
                <div>
                  <div className="flex items-center gap-2">
                    <h2 className="text-lg font-bold text-white">{selectedRole.name}</h2>
                    <span className="text-[11px] font-mono px-2 py-0.5 rounded-md bg-slate-700 text-slate-300 border border-slate-600">
                      {selectedRole.id}
                    </span>
                  </div>
                  <p className="text-xs text-indigo-300 mt-0.5 font-medium">
                    {selectedRole.portalTitle}
                  </p>
                </div>
              </div>
              <span className={`px-2.5 py-1 rounded-full text-xs font-semibold border self-start sm:self-auto ${selectedRole.badgeColor}`}>
                {selectedRole.tagText}
              </span>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs">
              <div className="bg-slate-900/60 p-3.5 rounded-xl border border-slate-800 space-y-1">
                <span className="font-semibold text-slate-400 uppercase text-[10px] tracking-wider block">Phạm vi Dữ liệu (Data Scope):</span>
                <span className="text-slate-200 font-medium">{selectedRole.scope}</span>
              </div>
              <div className="bg-slate-900/60 p-3.5 rounded-xl border border-slate-800 space-y-1">
                <span className="font-semibold text-slate-400 uppercase text-[10px] tracking-wider block">Số lượng Quyền Hạt nhân:</span>
                <span className="text-emerald-400 font-mono font-bold text-sm">{selectedRole.permissionsCount} permissions</span>
              </div>
            </div>

            <div className="p-3.5 bg-amber-950/30 border border-amber-800/40 rounded-xl text-amber-200 text-xs flex items-start gap-2.5">
              <AlertTriangle size={16} className="text-amber-400 shrink-0 mt-0.5" />
              <div>
                <strong className="text-amber-300 block mb-0.5">Nguyên tắc Phân Tách Trách Nhiệm (SoD Invariant):</strong>
                <span>{selectedRole.sodRule}</span>
              </div>
            </div>
          </div>

          {/* AUDIT MATRIX MINI-CARD */}
          <div className="lg:col-span-4 bg-slate-800/90 border border-slate-700/70 rounded-2xl p-5 shadow-sm flex flex-col justify-between">
            <div>
              <h3 className="text-sm font-bold text-white mb-2 flex items-center gap-2">
                <Layers size={16} className="text-indigo-400" />
                <span>Thống Kê Menu Sidebar Của Role</span>
              </h3>
              <p className="text-xs text-slate-400 mb-4">
                Chỉ hiển thị các màn hình mà vai trò sở hữu quyền thực thi chính (Zero Role Bypass).
              </p>

              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs p-2 rounded-lg bg-emerald-950/30 border border-emerald-800/40 text-emerald-300">
                  <span className="flex items-center gap-1.5 font-medium">
                    <CheckCircle2 size={14} className="text-emerald-400" />
                    <span>Mục Menu Được Hiển Thị:</span>
                  </span>
                  <strong className="font-mono text-sm">{selectedRole.allowedScreens.length}</strong>
                </div>

                <div className="flex items-center justify-between text-xs p-2 rounded-lg bg-rose-950/30 border border-rose-800/40 text-rose-300">
                  <span className="flex items-center gap-1.5 font-medium">
                    <XCircle size={14} className="text-rose-400" />
                    <span>Mục Bị Ẩn Hoàn Toàn (Chặn SoD):</span>
                  </span>
                  <strong className="font-mono text-sm">{selectedRole.forbiddenScreens.length}</strong>
                </div>
              </div>
            </div>

            <div className="mt-4 pt-3 border-t border-slate-700/60 flex items-center justify-between text-xs text-slate-400">
              <span>Mô phỏng cuộn trang 50 dòng:</span>
              <label className="flex items-center gap-2 cursor-pointer">
                <span className="text-[11px]">{stressScrollActive ? 'BẬT' : 'TẮT'}</span>
                <input
                  type="checkbox"
                  checked={stressScrollActive}
                  onChange={(e) => setStressScrollActive(e.target.checked)}
                  className="rounded text-indigo-600 focus:ring-indigo-500 h-4 w-4 bg-slate-900 border-slate-700"
                />
              </label>
            </div>
          </div>
        </div>

        {/* KHỐI 2: TAB CHỌN MÀN HÌNH MÔ PHỎNG CHI TIẾT */}
        <div className="bg-slate-800/60 border border-slate-700/60 rounded-2xl p-2 flex flex-wrap gap-1.5 text-xs">
          <button
            onClick={() => setActiveScreenTab('overview')}
            className={`px-3 py-1.5 rounded-xl font-medium transition ${
              activeScreenTab === 'overview' ? 'bg-indigo-600 text-white font-semibold' : 'text-slate-300 hover:bg-slate-700/70'
            }`}
          >
            📋 Bảng Đối Soát Quyền Menu (Toàn bộ 11 màn hình)
          </button>
          <button
            onClick={() => setActiveScreenTab('payroll')}
            className={`px-3 py-1.5 rounded-xl font-medium transition flex items-center gap-1.5 ${
              activeScreenTab === 'payroll' ? 'bg-indigo-600 text-white font-semibold' : 'text-slate-300 hover:bg-slate-700/70'
            }`}
          >
            <BadgeDollarSign size={14} />
            <span>Màn hình Bảng Lương (SoD Demo)</span>
          </button>
          <button
            onClick={() => setActiveScreenTab('users')}
            className={`px-3 py-1.5 rounded-xl font-medium transition flex items-center gap-1.5 ${
              activeScreenTab === 'users' ? 'bg-indigo-600 text-white font-semibold' : 'text-slate-300 hover:bg-slate-700/70'
            }`}
          >
            <Users size={14} />
            <span>Hồ Sơ Nhân Sự (Masking Lương/STK Demo)</span>
          </button>
          <button
            onClick={() => setActiveScreenTab('leaves')}
            className={`px-3 py-1.5 rounded-xl font-medium transition flex items-center gap-1.5 ${
              activeScreenTab === 'leaves' ? 'bg-indigo-600 text-white font-semibold' : 'text-slate-300 hover:bg-slate-700/70'
            }`}
          >
            <FileText size={14} />
            <span>Phê Duyệt Đơn (Cấm Tự Duyệt Demo)</span>
          </button>
          <button
            onClick={() => setActiveScreenTab('employee-portal')}
            className={`px-3 py-1.5 rounded-xl font-medium transition flex items-center gap-1.5 ${
              activeScreenTab === 'employee-portal' ? 'bg-indigo-600 text-white font-semibold' : 'text-slate-300 hover:bg-slate-700/70'
            }`}
          >
            <Camera size={14} />
            <span>Cổng Nhân Viên (ESS + AI Face ID)</span>
          </button>
        </div>

        {/* KHỐI 3: NỘI DUNG MÔ PHỎNG DRAFT ĐỘNG CHI TIẾT */}
        {activeScreenTab === 'overview' && (
          <div className="bg-slate-800/90 border border-slate-700/80 rounded-2xl p-5 shadow-sm space-y-4">
            <div className="flex items-center justify-between pb-3 border-b border-slate-700/60">
              <div>
                <h3 className="text-base font-bold text-white flex items-center gap-2">
                  <CheckCircle2 className="text-indigo-400" size={18} />
                  <span>Bảng Ma Trận Hiển Thị Giao Diện Cho Vai Trò: {selectedRole.name}</span>
                </h3>
                <p className="text-xs text-slate-400 mt-1">
                  Kiểm chứng trạng thái hiển thị của từng mục menu trên Sidebar theo tiêu chuẩn Mục IV Ma trận v6.0.
                </p>
              </div>
            </div>

            <div className="overflow-x-auto rounded-xl border border-slate-700/70">
              <table className="w-full text-left text-xs text-slate-300">
                <thead className="bg-slate-900/90 text-slate-400 uppercase text-[10px] tracking-wider border-b border-slate-700/70">
                  <tr>
                    <th className="py-3 px-4 font-semibold">Phân Hệ</th>
                    <th className="py-3 px-4 font-semibold">Tên Mục Menu & Route</th>
                    <th className="py-3 px-4 font-semibold">Quyền Yêu Cầu</th>
                    <th className="py-3 px-4 font-semibold text-center">Trạng Thái Hiển Thị</th>
                    <th className="py-3 px-4 font-semibold">Lý Do Nghiệp Vụ / SoD Invariant</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800">
                  {SCREENS_CATALOG.map((screen) => {
                    const isVisible = hasScreenAccess(screen.id);
                    return (
                      <tr key={screen.id} className="hover:bg-slate-700/30 transition">
                        <td className="py-3 px-4 text-slate-400 font-medium">{screen.group}</td>
                        <td className="py-3 px-4">
                          <div className="font-semibold text-white">{screen.name}</div>
                          <div className="text-[11px] font-mono text-slate-400">{screen.route}</div>
                        </td>
                        <td className="py-3 px-4 font-mono text-[11px] text-indigo-300">{screen.reqPerm}</td>
                        <td className="py-3 px-4 text-center">
                          {isVisible ? (
                            <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-[11px] font-semibold bg-emerald-950/60 text-emerald-300 border border-emerald-700/50">
                              <CheckCircle2 size={12} /> HIỂN THỊ
                            </span>
                          ) : (
                            <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-[11px] font-semibold bg-slate-800 text-slate-400 border border-slate-700">
                              <XCircle size={12} /> BỊ ẨN 100%
                            </span>
                          )}
                        </td>
                        <td className="py-3 px-4 text-slate-400">
                          {isVisible ? (
                            <span className="text-emerald-300 font-medium">Hợp lệ — Sở hữu quyền thực thi</span>
                          ) : screen.id === 'payroll' ? (
                            <span className="text-rose-400 font-medium">Bảo vệ SoD — Cô lập khỏi số liệu tài chính</span>
                          ) : screen.id === 'schedules' ? (
                            <span className="text-slate-400">Không có thẩm quyền phân công ca</span>
                          ) : (
                            <span className="text-slate-400">Không thuộc phạm vi chuyên trách</span>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* KHỐI 3B: MÀN HÌNH BẢNG LƯƠNG MÔ PHỎNG SOD CHUẨN */}
        {activeScreenTab === 'payroll' && (
          <div className="bg-slate-800/90 border border-slate-700/80 rounded-2xl p-5 shadow-sm space-y-5">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-slate-700/60">
              <div>
                <h3 className="text-base font-bold text-white flex items-center gap-2">
                  <BadgeDollarSign className="text-emerald-400" size={20} />
                  <span>Mô Phỏng Phân Tách Trách Nhiệm Tiền Lương (Maker - Checker - Approver)</span>
                </h3>
                <p className="text-xs text-slate-400 mt-0.5">
                  Đang đứng dưới góc nhìn vai trò: <strong className="text-white">{selectedRole.name}</strong>
                </p>
              </div>

              {/* CONTROLS CHỌN TRẠNG THÁI KỲ LƯƠNG MÔ PHỎNG */}
              <div className="flex items-center gap-2 text-xs">
                <span className="text-slate-400">Trạng thái kỳ:</span>
                <select
                  value={payrollState}
                  onChange={(e) => setPayrollState(e.target.value)}
                  className="bg-slate-900 border border-slate-700 text-white text-xs rounded-lg px-2.5 py-1.5 focus:outline-none focus:ring-1 focus:ring-indigo-500"
                >
                  <option value="DRAFT">1. DRAFT (Mới khởi tạo)</option>
                  <option value="CALCULATED">2. CALCULATED (Kế toán đã tính)</option>
                  <option value="APPROVED">3. APPROVED (Giám đốc đã thẩm tra)</option>
                  <option value="SIGNED_LOCKED">4. SIGNED_LOCKED (CEO đã ký số PKI)</option>
                  <option value="EXPORTED">5. EXPORTED (Đã xuất UNC Ngân hàng)</option>
                  <option value="PAID">6. PAID (Đã giải ngân hoàn tất)</option>
                </select>
              </div>
            </div>

            {/* KIỂM TRA QUYỀN TRUY CẬP BẢNG LƯƠNG */}
            {!hasScreenAccess('payroll') ? (
              <div className="p-8 rounded-2xl bg-rose-950/20 border border-rose-800/40 text-center space-y-3">
                <div className="w-12 h-12 rounded-full bg-rose-900/40 text-rose-400 flex items-center justify-center mx-auto">
                  <Lock size={24} />
                </div>
                <h4 className="text-base font-bold text-rose-300">
                  Truy Cập Bị Chặn Hoàn Toàn (403 Forbidden / SoD Invariant)
                </h4>
                <p className="text-xs text-slate-300 max-w-lg mx-auto">
                  Vai trò <strong>{selectedRole.name}</strong> không sở hữu quyền <code>payroll:calculate</code> hoặc <code>payroll:approve</code>. Hệ thống ẩn hoàn toàn menu này trên Sidebar để chống lộ dữ liệu lương theo nguyên tắc Phân tách trách nhiệm.
                </p>
              </div>
            ) : (
              <div className="space-y-4">
                {/* TOOLBAR NÚT HÀNH ĐỘNG THEO MA TRẬN PHÂN QUYỀN V6.0 */}
                <div className="flex flex-wrap items-center justify-between gap-3 p-4 bg-slate-900/80 rounded-xl border border-slate-700/80">
                  <div className="flex items-center gap-2 text-xs">
                    <span className="text-slate-400">Trạng thái hiện tại:</span>
                    <span className="px-2.5 py-1 rounded-full font-mono font-bold bg-indigo-950 text-indigo-300 border border-indigo-700/50">
                      {payrollState}
                    </span>
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    {/* MAKER ACTIONS (CHỈ DÀNH CHO KẾ TOÁN LƯƠNG) */}
                    {selectedRoleId === 'ROLE_PAYROLL_OFFICER' && (
                      <>
                        {(payrollState === 'DRAFT' || payrollState === 'CALCULATED') && (
                          <button
                            onClick={() => {
                              notification.success({ message: 'Thao tác thành công', description: 'Kế toán (Maker) đã tính toán lại bảng lương kỳ này!' });
                              setPayrollState('CALCULATED');
                            }}
                            className="px-3 py-1.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                          >
                            <Sparkles size={14} />
                            <span>Tính toán bảng lương (Maker)</span>
                          </button>
                        )}
                        {payrollState === 'SIGNED_LOCKED' && (
                          <button
                            onClick={() => {
                              notification.success({ message: 'Tải file UNC thành công', description: 'Đã xuất file UNC kèm chữ ký số SHA-256 sang trạng thái EXPORTED!' });
                              setPayrollState('EXPORTED');
                            }}
                            className="px-3 py-1.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                          >
                            <Download size={14} />
                            <span>Tải Lệnh Chi / UNC Ngân Hàng</span>
                          </button>
                        )}
                        {payrollState === 'EXPORTED' && (
                          <button
                            onClick={() => {
                              notification.success({ message: 'Đã xác nhận thanh toán', description: 'Kỳ lương đã đóng vĩnh viễn (PAID)!' });
                              setPayrollState('PAID');
                            }}
                            className="px-3 py-1.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                          >
                            <CheckCircle2 size={14} />
                            <span>Xác nhận Đã Giải Ngân (PAID)</span>
                          </button>
                        )}
                      </>
                    )}

                    {/* CHECKER & APPROVER ACTIONS (CHỈ DÀNH CHO BAN GIÁM ĐỐC) */}
                    {selectedRoleId === 'ROLE_EXECUTIVE' && (
                      <>
                        {payrollState === 'CALCULATED' && (
                          <>
                            <button
                              onClick={() => {
                                notification.success({ message: 'Đã thẩm tra bảng lương', description: 'Giám đốc (Checker) đã phê duyệt, chuyển sang APPROVED chờ ký số!' });
                                setPayrollState('APPROVED');
                              }}
                              className="px-3 py-1.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                            >
                              <CheckCircle2 size={14} />
                              <span>Thẩm tra & Phê duyệt (Checker)</span>
                            </button>
                            <button
                              onClick={() => {
                                notification.warning({ message: 'Đã trả về bảng lương', description: 'Kỳ lương bị trả về Kế toán yêu cầu sửa!' });
                                setPayrollState('DRAFT');
                              }}
                              className="px-3 py-1.5 bg-rose-600 hover:bg-rose-500 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                            >
                              <RotateCcw size={14} />
                              <span>Trả về yêu cầu sửa</span>
                            </button>
                          </>
                        )}

                        {payrollState === 'APPROVED' && (
                          <button
                            onClick={() => setPkiModalVisible(true)}
                            className="px-3 py-1.5 bg-amber-600 hover:bg-amber-500 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                          >
                            <KeyRound size={14} />
                            <span>Ký Số PKI RSA 2048 & Khóa Sổ (Approver)</span>
                          </button>
                        )}

                        {(payrollState === 'SIGNED_LOCKED' || payrollState === 'EXPORTED') && (
                          <button
                            onClick={() => {
                              notification.info({ message: 'Mở lại kỳ lương', description: 'Đã mở khóa kỳ lương có audit log!' });
                              setPayrollState('DRAFT');
                            }}
                            className="px-3 py-1.5 bg-slate-700 hover:bg-slate-600 text-slate-200 rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1.5"
                          >
                            <RotateCcw size={14} />
                            <span>Mở lại kỳ lương (Reopen)</span>
                          </button>
                        )}
                      </>
                    )}

                    {/* NÚT XUẤT EXCEL (CHUNG CHO KẾ TOÁN VÀ GIÁM ĐỐC) */}
                    <button
                      onClick={() => notification.info({ message: 'Xuất Excel nội bộ', description: 'File tự động gắn watermark "Nội bộ - Bảo mật" và ghi log kiểm toán!' })}
                      className="px-3 py-1.5 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-xs font-semibold border border-slate-700 flex items-center gap-1.5"
                    >
                      <Download size={14} />
                      <span>Xuất Excel Nội Bộ</span>
                    </button>
                  </div>
                </div>

                {/* BẢNG DỮ LIỆU LƯƠNG MÔ PHỎNG */}
                <div className="overflow-x-auto rounded-xl border border-slate-700/70">
                  <table className="w-full text-left text-xs text-slate-300">
                    <thead className="bg-slate-900/90 text-slate-400 uppercase text-[10px] tracking-wider border-b border-slate-700/70">
                      <tr>
                        <th className="py-3 px-4 font-semibold">Mã NV & Họ Tên</th>
                        <th className="py-3 px-4 font-semibold">Phòng Ban</th>
                        <th className="py-3 px-4 font-semibold text-center">Công Thực Tế</th>
                        <th className="py-3 px-4 font-semibold text-right">Lương Cơ Bản</th>
                        <th className="py-3 px-4 font-semibold text-right">Phụ Cấp</th>
                        <th className="py-3 px-4 font-semibold text-right">Thực Lĩnh</th>
                        <th className="py-3 px-4 font-semibold">Tài Khoản NH</th>
                        <th className="py-3 px-4 font-semibold text-center">Trạng Thái</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-800">
                      <tr className="hover:bg-slate-700/30">
                        <td className="py-3 px-4">
                          <div className="font-semibold text-white">Nguyễn Văn An</div>
                          <div className="text-[10px] font-mono text-slate-400">EMP001</div>
                        </td>
                        <td className="py-3 px-4 text-slate-300">Phòng Kỹ thuật</td>
                        <td className="py-3 px-4 text-center font-mono">22 / 22 ngày</td>
                        <td className="py-3 px-4 text-right font-mono text-slate-200">18,000,000 đ</td>
                        <td className="py-3 px-4 text-right font-mono text-slate-200">2,500,000 đ</td>
                        <td className="py-3 px-4 text-right font-mono font-bold text-emerald-400">19,850,000 đ</td>
                        <td className="py-3 px-4 font-mono text-slate-300">1029384756 (VietinBank)</td>
                        <td className="py-3 px-4 text-center">
                          <span className="px-2 py-0.5 rounded-full text-[10px] font-medium bg-emerald-950 text-emerald-300 border border-emerald-800/40">
                            Đã đối soát
                          </span>
                        </td>
                      </tr>
                      <tr className="hover:bg-slate-700/30">
                        <td className="py-3 px-4">
                          <div className="font-semibold text-white">Trần Thị Bích</div>
                          <div className="text-[10px] font-mono text-slate-400">EMP002</div>
                        </td>
                        <td className="py-3 px-4 text-slate-300">Phòng Nhân sự</td>
                        <td className="py-3 px-4 text-center font-mono">21 / 22 ngày</td>
                        <td className="py-3 px-4 text-right font-mono text-slate-200">15,000,000 đ</td>
                        <td className="py-3 px-4 text-right font-mono text-slate-200">1,500,000 đ</td>
                        <td className="py-3 px-4 text-right font-mono font-bold text-emerald-400">15,820,000 đ</td>
                        <td className="py-3 px-4 font-mono text-slate-300">
                          9876543210 (Vietcombank){' '}
                          <span className="text-[10px] text-amber-400 font-sans" title="Đổi trong tháng">[⚠️ STK mới]</span>
                        </td>
                        <td className="py-3 px-4 text-center">
                          <span className="px-2 py-0.5 rounded-full text-[10px] font-medium bg-emerald-950 text-emerald-300 border border-emerald-800/40">
                            Đã đối soát
                          </span>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </div>
            )}
          </div>
        )}

        {/* KHỐI 3C: MÀN HÌNH HỒ SƠ NHÂN SỰ MÔ PHỎNG FIELD-LEVEL SECURITY */}
        {activeScreenTab === 'users' && (
          <div className="bg-slate-800/90 border border-slate-700/80 rounded-2xl p-5 shadow-sm space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-slate-700/60">
              <div>
                <h3 className="text-base font-bold text-white flex items-center gap-2">
                  <Users className="text-indigo-400" size={20} />
                  <span>Mô Phỏng Bảo Mật Trường Dữ Liệu (Field-Level Security & Action Controls)</span>
                </h3>
                <p className="text-xs text-slate-400 mt-0.5">
                  Cột Lương & Tài khoản Ngân hàng tự động chuyển sang masked <code>******</code> nếu không có quyền <code>user:read_financial</code>.
                </p>
              </div>

              {/* NÚT THÊM NHÂN VIÊN CHỈ HIỂN THỊ CHO HR OFFICER */}
              {selectedRoleId === 'ROLE_HR_OFFICER' ? (
                <button
                  onClick={() => notification.success({ message: 'HR Officer có quyền user:create', description: 'Mở form thêm hồ sơ nhân sự mới!' })}
                  className="px-3.5 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs flex items-center gap-1.5"
                >
                  <Users size={14} />
                  <span>+ Thêm Nhân Viên Mới (user:create)</span>
                </button>
              ) : (
                <span className="text-xs text-slate-400 italic bg-slate-900/60 px-3 py-1.5 rounded-lg border border-slate-700/60">
                  [Nút Thêm Nhân Viên Bị Ẩn Đối Với {selectedRole.shortName}]
                </span>
              )}
            </div>

            {/* BẢNG NHÂN SỰ VỚI CHÍNH SÁCH MASKING */}
            <div className="overflow-x-auto rounded-xl border border-slate-700/70">
              <table className="w-full text-left text-xs text-slate-300">
                <thead className="bg-slate-900/90 text-slate-400 uppercase text-[10px] tracking-wider border-b border-slate-700/70">
                  <tr>
                    <th className="py-3 px-4 font-semibold">Họ Tên & Email</th>
                    <th className="py-3 px-4 font-semibold">Phòng Ban</th>
                    <th className="py-3 px-4 font-semibold">Ca Làm Việc</th>
                    <th className="py-3 px-4 font-semibold text-right">Lương Cơ Bản</th>
                    <th className="py-3 px-4 font-semibold">Số Tài Khoản NH</th>
                    <th className="py-3 px-4 font-semibold text-center">Face ID</th>
                    <th className="py-3 px-4 font-semibold text-right">Thao Tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800">
                  <tr className="hover:bg-slate-700/30">
                    <td className="py-3 px-4">
                      <div className="font-semibold text-white">Nguyễn Văn An</div>
                      <div className="text-[10px] text-slate-400">an.nguyen@company.com</div>
                    </td>
                    <td className="py-3 px-4 text-slate-300">Phòng Kỹ thuật</td>
                    <td className="py-3 px-4 text-slate-300">Ca Hành chính (08:00 - 17:30)</td>
                    <td className="py-3 px-4 text-right font-mono">
                      {selectedRoleId === 'ROLE_PAYROLL_OFFICER' || selectedRoleId === 'ROLE_EXECUTIVE' ? (
                        <span className="text-emerald-400 font-semibold">18,000,000 đ</span>
                      ) : (
                        <span className="text-slate-400 font-mono tracking-widest font-semibold" title="Bảo mật tài chính">******</span>
                      )}
                    </td>
                    <td className="py-3 px-4 font-mono">
                      {selectedRoleId === 'ROLE_PAYROLL_OFFICER' || selectedRoleId === 'ROLE_EXECUTIVE' ? (
                        <span className="text-slate-200">1029384756 (VietinBank)</span>
                      ) : (
                        <span className="text-slate-400 font-mono tracking-widest font-semibold" title="Bảo mật tài chính">******</span>
                      )}
                    </td>
                    <td className="py-3 px-4 text-center">
                      <span className="px-2 py-0.5 rounded-full text-[10px] font-medium bg-emerald-950 text-emerald-300 border border-emerald-800/40">
                        Đã đăng ký
                      </span>
                    </td>
                    <td className="py-3 px-4 text-right">
                      {selectedRoleId === 'ROLE_HR_OFFICER' ? (
                        <button className="px-2 py-1 bg-teal-900/40 hover:bg-teal-800/60 text-teal-300 rounded text-xs transition">
                          Sửa / Quét Face
                        </button>
                      ) : selectedRoleId === 'ROLE_ADMIN' ? (
                        <button className="px-2 py-1 bg-rose-900/40 hover:bg-rose-800/60 text-rose-300 rounded text-xs transition">
                          Khóa khẩn cấp
                        </button>
                      ) : (
                        <span className="text-slate-400 text-[11px]">Chỉ đọc</span>
                      )}
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* KHỐI 3D: MÔ PHỎNG PHÊ DUYỆT ĐƠN (CẤM TỰ DUYỆT) */}
        {activeScreenTab === 'leaves' && (
          <div className="bg-slate-800/90 border border-slate-700/80 rounded-2xl p-5 shadow-sm space-y-4">
            <div className="pb-3 border-b border-slate-700/60">
              <h3 className="text-base font-bold text-white flex items-center gap-2">
                <FileText className="text-amber-400" size={20} />
                <span>Mô Phỏng Bất Biến Cấm Tự Duyệt Đơn (No Self-Approval Invariant)</span>
              </h3>
              <p className="text-xs text-slate-400 mt-0.5">
                Quy tắc bất biến: Nếu <code>applicant_id == current_user_id</code> $\implies$ Vô hiệu hóa nút duyệt, chuyển sang nhãn xám.
              </p>
            </div>

            <div className="space-y-3">
              {/* ĐƠN 1: ĐƠN CỦA CHÍNH MÌNH */}
              <div className="p-4 rounded-xl bg-slate-900/80 border border-amber-800/40 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <div>
                  <div className="flex items-center gap-2">
                    <span className="font-bold text-white text-sm">Đơn xin nghỉ phép năm (3 ngày)</span>
                    <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-amber-950 text-amber-300 border border-amber-800/50">
                      Chính bạn nộp (Self-Applicant)
                    </span>
                  </div>
                  <p className="text-xs text-slate-400 mt-1">
                    Người nộp: <strong>{selectedRole.name}</strong> • Lý do: Việc gia đình cá nhân
                  </p>
                </div>

                <div className="flex items-center gap-2">
                  <span className="px-3 py-1.5 rounded-lg text-xs font-semibold bg-slate-800 text-slate-400 border border-slate-700 cursor-not-allowed">
                    [Đơn của bạn - Chờ cấp trên duyệt]
                  </span>
                </div>
              </div>

              {/* ĐƠN 2: ĐƠN CỦA CẤP DƯỚI */}
              <div className="p-4 rounded-xl bg-slate-900/80 border border-slate-700 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <div>
                  <div className="flex items-center gap-2">
                    <span className="font-bold text-white text-sm">Đơn làm thêm giờ (OT 4 giờ)</span>
                    <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-indigo-950 text-indigo-300 border border-indigo-800/50">
                      Nhân viên cấp dưới
                    </span>
                  </div>
                  <p className="text-xs text-slate-400 mt-1">
                    Người nộp: <strong>Lê Hoàng Nam (Nhân viên Kỹ thuật)</strong> • Dự án Onboarding
                  </p>
                </div>

                <div className="flex items-center gap-2">
                  {selectedRoleId === 'ROLE_LINE_MANAGER' || selectedRoleId === 'ROLE_HR_OFFICER' || selectedRoleId === 'ROLE_EXECUTIVE' ? (
                    <>
                      <button
                        onClick={() => notification.success({ message: 'Đã phê duyệt', description: 'Đã duyệt đơn OT của nhân viên Lê Hoàng Nam!' })}
                        className="px-3 py-1.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold shadow-xs flex items-center gap-1"
                      >
                        <Check size={14} /> Duyệt đơn
                      </button>
                      <button
                        onClick={() => notification.warning({ message: 'Đã từ chối', description: 'Đã từ chối đơn của nhân viên Lê Hoàng Nam!' })}
                        className="px-3 py-1.5 bg-rose-600 hover:bg-rose-500 text-white rounded-lg text-xs font-semibold shadow-xs"
                      >
                        Từ chối
                      </button>
                    </>
                  ) : (
                    <span className="text-xs text-slate-400 italic">[Chỉ xem - Không có thẩm quyền duyệt]</span>
                  )}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* KHỐI 3E: CỔNG NHÂN VIÊN ESS MÔ PHỎNG */}
        {activeScreenTab === 'employee-portal' && (
          <div className="bg-slate-800/90 border border-slate-700/80 rounded-2xl p-5 shadow-sm space-y-4">
            <div className="pb-3 border-b border-slate-700/60 flex items-center justify-between">
              <div>
                <h3 className="text-base font-bold text-white flex items-center gap-2">
                  <Laptop className="text-indigo-400" size={20} />
                  <span>Cổng Nhân Viên Tự Phục Vụ (Employee Self-Service - ESS)</span>
                </h3>
                <p className="text-xs text-slate-400 mt-0.5">
                  Tất cả mọi nhân sự trong công ty (kể cả Giám đốc và Admin) đều sở hữu Cổng cá nhân này.
                </p>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {/* CAMERA DEMO WIDGET */}
              <div className="bg-slate-900/90 rounded-2xl border border-slate-700/80 p-5 text-center space-y-3">
                <div className="w-14 h-14 rounded-2xl bg-indigo-950/60 text-indigo-400 flex items-center justify-center mx-auto border border-indigo-700/50">
                  <Camera size={28} />
                </div>
                <h4 className="text-sm font-bold text-white">Chấm Công Nhận Diện Khuôn Mặt (AI Face ID)</h4>
                <p className="text-xs text-slate-400 max-w-xs mx-auto">
                  Tích hợp Anti-spoofing thụ động MiniFASNetV2 + Kiểm tra Geofence GPS bán kính 100m.
                </p>
                <div className="flex justify-center gap-2 pt-2">
                  <button
                    onClick={() => notification.success({ message: 'Check-in thành công', description: 'Đã ghi nhận điểm danh vào ca lúc ' + new Date().toLocaleTimeString('vi-VN') })}
                    className="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-xs"
                  >
                    Điểm danh Vào Ca
                  </button>
                  <button
                    onClick={() => notification.success({ message: 'Check-out thành công', description: 'Đã ghi nhận điểm danh tan ca lúc ' + new Date().toLocaleTimeString('vi-VN') })}
                    className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs"
                  >
                    Điểm danh Tan Ca
                  </button>
                </div>
              </div>

              {/* THÔNG TIN CÁ NHÂN & STK NGÂN HÀNG */}
              <div className="bg-slate-900/90 rounded-2xl border border-slate-700/80 p-5 space-y-3">
                <h4 className="text-sm font-bold text-white flex items-center gap-2">
                  <BadgeDollarSign size={16} className="text-emerald-400" />
                  <span>Tài Khoản Nhận Lương & Phiếu Lương (Payslip)</span>
                </h4>
                <div className="text-xs space-y-2 text-slate-300">
                  <div className="flex justify-between p-2.5 rounded-lg bg-slate-800/80 border border-slate-700/60">
                    <span className="text-slate-400">Số tài khoản nhận lương:</span>
                    <span className="font-mono font-semibold text-white">1029384756 (VietinBank)</span>
                  </div>
                  <div className="flex justify-between p-2.5 rounded-lg bg-slate-800/80 border border-slate-700/60">
                    <span className="text-slate-400">Khóa đổi STK kỳ này:</span>
                    <span className="text-emerald-400 font-medium">Đang mở (Cách kỳ chốt &gt; 3 ngày)</span>
                  </div>
                </div>
                <div className="pt-2 flex justify-end">
                  <button
                    onClick={() => notification.info({ message: 'Phiếu lương cá nhân', description: 'Đang mở phiếu lương điện tử tháng gần nhất!' })}
                    className="px-3.5 py-1.5 bg-slate-800 hover:bg-slate-700 text-slate-200 rounded-lg text-xs font-semibold border border-slate-700"
                  >
                    Xem Phiếu Lương Tháng Này
                  </button>
                </div>
              </div>
            </div>
          </div>
        )}

        {/* KHỐI 4: SCROLL STRESS TESTER (NẾU ĐƯỢC BẬT) */}
        {stressScrollActive && (
          <div className="bg-slate-800/90 border border-indigo-500/50 rounded-2xl p-5 shadow-sm space-y-3">
            <div className="flex items-center justify-between pb-2 border-b border-slate-700">
              <h4 className="text-sm font-bold text-indigo-300 flex items-center gap-2">
                <Activity size={16} />
                <span>Scroll Stress Test (50 Dòng Dữ Liệu Nhân Sự Mô Phỏng)</span>
              </h4>
              <span className="text-xs text-slate-400">Kiểm chứng Header và Sidebar không trôi</span>
            </div>
            <div className="max-h-64 overflow-y-auto rounded-xl border border-slate-700 divide-y divide-slate-800 bg-slate-900 text-xs">
              {Array.from({ length: 50 }).map((_, idx) => (
                <div key={idx} className="p-2.5 flex items-center justify-between hover:bg-slate-800/50">
                  <span className="text-slate-300 font-medium">Nhân viên Thử nghiệm #{idx + 1}</span>
                  <span className="text-slate-400 font-mono">EMP_{1000 + idx}</span>
                  <span className="text-emerald-400">Đang hoạt động</span>
                </div>
              ))}
            </div>
          </div>
        )}
      </main>

      {/* MODAL KÝ SỐ PKI RSA 2048 CHO APPROVER */}
      <Modal
        title="Ký Số Điện Tử PKI RSA 2048 & Khóa Sổ Lệnh Chi"
        open={pkiModalVisible}
        onCancel={() => setPkiModalVisible(false)}
        footer={null}
        destroyOnHidden
      >
        <div className="space-y-4 pt-2 text-xs">
          <p className="text-slate-600">
            Bạn đang thực hiện ký số điện tử với tư cách <strong>Đại diện pháp luật / Ban Giám Đốc (Approver)</strong>. Lệnh chi lương sẽ được niêm phong bất biến và sinh mã băm SHA-256.
          </p>
          <div className="p-3 bg-slate-100 rounded-lg font-mono text-[11px] text-slate-700 break-all border border-slate-200">
            <strong>SHA-256 Canonical Hash:</strong>
            <div className="mt-1">e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855</div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button
              onClick={() => setPkiModalVisible(false)}
              className="px-3 py-1.5 border border-slate-300 rounded-lg text-slate-700 font-medium"
            >
              Hủy
            </button>
            <button
              onClick={() => {
                notification.success({ message: 'Ký số PKI thành công', description: 'Đã ký số RSA 2048 và khóa sổ lệnh chi (SIGNED_LOCKED)!' });
                setPayrollState('SIGNED_LOCKED');
                setPkiModalVisible(false);
              }}
              className="px-4 py-1.5 bg-amber-600 hover:bg-amber-500 text-white rounded-lg font-semibold"
            >
              Ký Số Xác Nhận Niêm Phong
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
