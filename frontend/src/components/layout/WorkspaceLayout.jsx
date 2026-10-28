import React, { useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  Activity, BadgeDollarSign, Building2, CalendarDays, CalendarClock, Camera, ChevronDown,
  Clock, FileCheck, FileText, History, KeyRound, LayoutDashboard, LogOut,
  Menu, Network, Shield, ShieldAlert, Sliders, UserPlus, UserRound, Users, Wallet, X,
} from 'lucide-react';
import { notification } from 'antd';
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { useAuth } from '../../context/AuthContext';
import { getUiRoute, getVisibleUiRoutes } from '../../config/roleUiMap';
import { getRoleLabel } from '../../utils/displayLabels';

const icons = {
  '/employee/dashboard': Camera,
  '/employee/history': History,
  '/employee/schedule': CalendarDays,
  '/employee/leaves': FileText,
  '/employee/late-requests': FileText,
  '/employee/profile': UserRound,
  '/employee/compensation': Wallet,
  '/admin/dashboard': LayoutDashboard,
  '/admin/users': Users,
  '/admin/users/add': UserPlus,
  '/admin/branches': Building2,
  '/admin/departments': Network,
  '/admin/schedules': CalendarDays,
  '/admin/shifts': Clock,
  '/admin/attendance': Clock,
  '/admin/timesheets': CalendarClock,
  '/admin/leaves': FileCheck,
  '/admin/late-requests': FileCheck,
  '/admin/payroll': BadgeDollarSign,
  '/admin/payroll-adjustments': BadgeDollarSign,
  '/admin/advances': Wallet,
  '/admin/disbursements': BadgeDollarSign,
  '/admin/compensation': Wallet,
  '/admin/audit-logs': ShieldAlert,
  '/admin/metadata': Sliders,
  '/admin/system-monitoring': Activity,
  '/admin/roles': Shield,
};

export const WorkspaceLayout = () => {
  const { user, role, permissions, logout } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [notify, notificationHolder] = notification.useNotification();
  const visibleRoutes = getVisibleUiRoutes(permissions);
  const hasBusinessAccess = visibleRoutes.some((entry) => entry.portal === 'admin');
  const pageTitle = getUiRoute(location.pathname)?.label || 'Không gian làm việc';
  const sections = visibleRoutes.reduce((result, entry) => {
    const key = `${entry.portal}:${entry.section}`;
    let section = result.find((item) => item.key === key);
    if (!section) {
      section = { key, title: entry.section, portal: entry.portal, routes: [] };
      result.push(section);
    }
    section.routes.push(entry);
    return result;
  }, []);
  const orderedSections = hasBusinessAccess
    ? [...sections.filter((section) => section.portal === 'admin'), ...sections.filter((section) => section.portal === 'employee')]
    : sections;
  const activeRoute = visibleRoutes.find((entry) => entry.path === location.pathname);
  const activeSection = activeRoute ? `${activeRoute.portal}:${activeRoute.section}` : orderedSections[0]?.key;
  const [openSections, setOpenSections] = useState(() => new Set(activeSection ? [activeSection] : []));

  useEffect(() => {
    if (activeSection) {
      setOpenSections((current) => new Set([...current, activeSection]));
    }
  }, [activeSection]);

  const toggleSection = (key) => setOpenSections((current) => {
    const next = new Set(current);
    if (next.has(key)) next.delete(key);
    else next.add(key);
    return next;
  });

  useEffect(() => {
    if (!hasBusinessAccess) return undefined;
    const client = new Client({
      webSocketFactory: () => new SockJS('/ws-attendance'),
      reconnectDelay: 5000,
      heartbeatIncoming: 4000,
      heartbeatOutgoing: 4000,
      onConnect: () => client.subscribe('/topic/leaves', (message) => {
        if (message.body) notify.info({ message: 'Thông báo đơn mới', description: message.body, placement: 'topRight', duration: 5 });
      }),
    });
    client.activate();
    return () => { client.deactivate(); };
  }, [hasBusinessAccess, notify]);

  return <div className="flex h-screen max-h-screen w-full overflow-hidden bg-slate-100">
    {notificationHolder}
    {sidebarOpen && <button type="button" aria-label="Đóng menu" onClick={() => setSidebarOpen(false)} className="fixed inset-0 z-40 bg-slate-950/50 lg:hidden" />}
    <aside className={`fixed inset-y-0 left-0 z-50 flex w-72 flex-col bg-slate-900 text-white transition-transform lg:static lg:shrink-0 lg:translate-x-0 ${sidebarOpen ? 'translate-x-0' : '-translate-x-full'}`}>
      <div className="flex h-16 shrink-0 items-center gap-3 border-b border-slate-800 px-5">
        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-indigo-600"><Camera size={19} /></div>
        <div className="min-w-0 flex-1"><div className="truncate text-sm font-bold">Chấm Công AI</div><div className="truncate text-xs text-slate-400">Không gian làm việc</div></div>
        <button type="button" aria-label="Đóng menu" onClick={() => setSidebarOpen(false)} className="rounded-lg p-2 text-slate-400 hover:bg-slate-800 lg:hidden"><X size={18} /></button>
      </div>
      <nav aria-label="Điều hướng chính" className="flex-1 space-y-2 overflow-y-auto px-3 py-4">
        {orderedSections.map((section, index) => {
          const isOpen = openSections.has(section.key);
          const isActiveSection = section.key === activeSection;
          const panelId = `sidebar-group-${index}`;
          return <div key={section.key} className={`rounded-xl border transition-colors ${isActiveSection ? 'border-slate-700 bg-slate-800/70' : 'border-slate-800/70 bg-slate-900'}`}>
          <button type="button" aria-expanded={isOpen} aria-controls={panelId} onClick={() => toggleSection(section.key)} className={`flex w-full items-center justify-between gap-2 rounded-xl px-3 py-3 text-left text-xs font-semibold uppercase tracking-wide transition hover:bg-slate-800 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-indigo-400 ${isActiveSection ? 'text-white' : 'text-slate-400'}`}>
            <span className="truncate" title={section.title}>{section.title}</span>
            <ChevronDown size={16} className={`shrink-0 transition-transform ${isOpen ? 'rotate-180' : ''}`} aria-hidden="true" />
          </button>
          {isOpen && <div id={panelId} className="space-y-1 px-2 pb-2">{section.routes.map((entry) => {
            const Icon = icons[entry.path] || LayoutDashboard;
            return <NavLink key={entry.path} to={entry.path} end onClick={() => setSidebarOpen(false)} className={({ isActive }) => `flex items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium transition ${isActive ? 'bg-indigo-600 text-white' : 'text-slate-300 hover:bg-slate-800 hover:text-white'}`}>
              <Icon size={18} className="shrink-0" /><span className="truncate" title={entry.label}>{entry.label}</span>
            </NavLink>;
          })}</div>}
        </div>})}
      </nav>
      <div className="shrink-0 border-t border-slate-800 bg-slate-950/40 p-4">
        <div className="mb-3 flex items-center gap-3">
          {user?.avatarPath
            ? <img src={user.avatarPath} alt="Ảnh đại diện" className="h-10 w-10 rounded-full border border-slate-700 object-cover" />
            : <div className="flex h-10 w-10 items-center justify-center rounded-full bg-slate-700 text-slate-300"><UserRound size={20} /></div>}
          <div className="min-w-0 flex-1">
            <div className="truncate text-xs font-semibold text-white" title={user?.fullName}>{user?.fullName || 'Người dùng'}</div>
            <div className="truncate text-[11px] text-slate-400" title={getRoleLabel(role)}>{getRoleLabel(role)}</div>
          </div>
        </div>
        <div className="flex gap-2">
          <button type="button" onClick={() => navigate('/change-password')} className="flex flex-1 items-center justify-center gap-1.5 rounded bg-slate-800 px-2 py-1.5 text-xs text-slate-300 transition hover:bg-slate-700"><KeyRound size={14} /><span>Đổi mật khẩu</span></button>
          <button type="button" aria-label="Đăng xuất" title="Đăng xuất" onClick={logout} className="flex items-center justify-center rounded bg-red-900/30 p-1.5 text-red-400 transition hover:bg-red-800/50"><LogOut size={16} /></button>
        </div>
      </div>
    </aside>
    <div className="flex min-w-0 flex-1 flex-col">
      <header className="flex h-16 shrink-0 items-center gap-3 border-b border-slate-200 bg-white px-4 shadow-sm sm:px-6">
        <div className="flex min-w-0 items-center gap-3">
          <button type="button" aria-label="Mở menu" onClick={() => setSidebarOpen(true)} className="rounded-lg p-2 text-slate-600 hover:bg-slate-100 lg:hidden"><Menu size={20} /></button>
          <h1 className="truncate text-base font-bold text-slate-900 sm:text-lg">{pageTitle}</h1>
        </div>
      </header>
      <main className="min-h-0 flex-1 overflow-y-auto overflow-x-hidden">
        <div className="mx-auto w-full max-w-7xl p-4 sm:p-6"><Outlet /></div>
      </main>
    </div>
  </div>;
};
