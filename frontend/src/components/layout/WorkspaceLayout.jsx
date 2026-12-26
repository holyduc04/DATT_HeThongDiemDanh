import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  Activity, BadgeDollarSign, Bell, Building2, CalendarDays, CalendarClock, Camera, CheckCheck, ChevronDown, ChevronRight,
  Clock, ExternalLink, FileCheck, FileText, History, KeyRound, LayoutDashboard, LogOut,
  Menu, Network, Shield, ShieldAlert, Sliders, UserPlus, UserRound, Users, Wallet, X,
} from 'lucide-react';
import { Popover, notification } from 'antd';
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { useAuth } from '../../context/AuthContext';
import { notificationApi } from '../../api/notificationApi';
import { UI_DOMAINS, getUiRoute, getVisibleUiRoutes } from '../../config/roleUiMap';
import { getRoleLabel } from '../../utils/displayLabels';
import { UI_MESSAGES } from '../../utils/uiMessages';
import { ChatbotWidget } from '../chatbot/ChatbotWidget';

const icons = {
  dashboard: LayoutDashboard,
  history: History,
  schedule: CalendarDays,
  leaves: FileCheck,
  'late-requests': FileText,
  profile: UserRound,
  compensation: Wallet,
  users: Users,
  'users/add': UserPlus,
  branches: Building2,
  organization: Network,
  departments: Network,
  schedules: CalendarDays,
  shifts: Clock,
  attendance: Clock,
  timesheets: CalendarClock,
  payroll: BadgeDollarSign,
  'payroll-adjustments': BadgeDollarSign,
  advances: Wallet,
  disbursements: BadgeDollarSign,
  'audit-logs': ShieldAlert,
  metadata: Sliders,
  policies: FileText,
  'system-monitoring': Activity,
  roles: Shield,
};

const domainIcons = {
  personal: UserRound,
  hr_org: Users,
  attendance_shift: CalendarClock,
  payroll: BadgeDollarSign,
  system: Shield,
};

const LEAVE_WS_PERMISSIONS = ['leave:approve', 'leave:approve_ot', 'leave:read_all', 'leave:read_scope', 'leave:read'];
const REMOTE_WS_PERMISSIONS = ['attendance:approve_remote'];

const NOTIFICATION_MODULE_LABELS = {
  PAYROLL: 'Bảng lương',
  DISBURSEMENT: 'Lệnh chi',
  TIMESHEET: 'Bảng công',
  SCHEDULE: 'Lịch làm việc',
  LEAVE: 'Đơn từ',
  ATTENDANCE: 'Chấm công',
  SYSTEM: 'Hệ thống',
};

const formatNotificationTime = (isoString) => {
  if (!isoString) return '';
  try {
    const date = new Date(isoString);
    if (Number.isNaN(date.getTime())) return '';
    return date.toLocaleString('vi-VN', {
      hour: '2-digit',
      minute: '2-digit',
      day: '2-digit',
      month: '2-digit',
    });
  } catch {
    return '';
  }
};

const parseWsNotification = (rawBody, defaultTitle) => {
  if (!rawBody) return null;
  try {
    const parsed = JSON.parse(rawBody);
    if (parsed && typeof parsed === 'object') {
      return {
        title: parsed.title || defaultTitle,
        description: parsed.message || parsed.description || '',
      };
    }
  } catch {
    // fallback plain text
  }
  return { title: defaultTitle, description: String(rawBody) };
};

export const WorkspaceLayout = () => {
  const { user, role, roles, permissions, logout } = useAuth();
  const currentUserId = user?.id;
  const location = useLocation();
  const navigate = useNavigate();
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [flyoutDomainId, setFlyoutDomainId] = useState(null);
  const [mobileOpenDomainId, setMobileOpenDomainId] = useState(null);
  const [workflowNotifications, setWorkflowNotifications] = useState([]);
  const [unreadNotifCount, setUnreadNotifCount] = useState(0);
  const [notifPopoverOpen, setNotifPopoverOpen] = useState(false);
  const [notify, notificationHolder] = notification.useNotification();
  const flyoutRef = useRef(null);
  const domainNavRef = useRef(null);

  const visibleRoutes = useMemo(
    () => getVisibleUiRoutes(permissions, [role, ...roles]),
    [permissions, role, roles]
  );
  const hasBusinessAccess = visibleRoutes.some((entry) => entry.domain !== 'personal');
  const canReceiveLeaveNotifications = useMemo(
    () => LEAVE_WS_PERMISSIONS.some((code) => permissions.includes(code)),
    [permissions]
  );
  const canReceiveRemoteNotifications = useMemo(
    () => REMOTE_WS_PERMISSIONS.some((code) => permissions.includes(code)),
    [permissions]
  );
  const activeRoute = visibleRoutes.find((entry) => entry.path === location.pathname) || getUiRoute(location.pathname);
  const activeDomainId = activeRoute?.domain || null;
  const activeDomainMeta = UI_DOMAINS.find((d) => d.id === activeDomainId) || null;
  const pageTitle = activeRoute?.label || 'Không gian làm việc';
  const roleDisplayName = user?.roleName || getRoleLabel(role);

  const visibleDomains = useMemo(() => {
    const grouped = UI_DOMAINS.map((meta) => {
      const domainRoutes = visibleRoutes.filter((r) => r.domain === meta.id);
      if (domainRoutes.length === 0) return null;
      const sections = domainRoutes.reduce((acc, entry) => {
        let sec = acc.find((s) => s.title === entry.section);
        if (!sec) {
          sec = { title: entry.section, routes: [] };
          acc.push(sec);
        }
        sec.routes.push(entry);
        return acc;
      }, []);
      return { ...meta, routes: domainRoutes, sections };
    }).filter(Boolean);

    if (hasBusinessAccess) {
      return [...grouped.filter((d) => d.id !== 'personal'), ...grouped.filter((d) => d.id === 'personal')];
    }
    return grouped;
  }, [visibleRoutes, hasBusinessAccess]);

  const activeFlyoutDomain = visibleDomains.find((d) => d.id === flyoutDomainId) || null;

  useEffect(() => {
    setFlyoutDomainId(null);
    if (activeDomainId) {
      setMobileOpenDomainId(activeDomainId);
    }
  }, [location.pathname, activeDomainId]);

  useEffect(() => {
    if (!flyoutDomainId) return undefined;
    const onMouseDown = (event) => {
      const clickedInsideFlyout = flyoutRef.current && flyoutRef.current.contains(event.target);
      const clickedInsideNav = domainNavRef.current && domainNavRef.current.contains(event.target);
      if (!clickedInsideFlyout && !clickedInsideNav) {
        setFlyoutDomainId(null);
      }
    };
    const onKeyDown = (event) => {
      if (event.key === 'Escape') {
        setFlyoutDomainId(null);
      }
    };
    document.addEventListener('mousedown', onMouseDown, true);
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('mousedown', onMouseDown, true);
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [flyoutDomainId]);

  const handleNotificationClick = useCallback(async (item) => {
    if (!item) return;
    setNotifPopoverOpen(false);
    if (!item.read && item.id) {
      setWorkflowNotifications((prev) =>
        prev.map((n) => (n.id === item.id ? { ...n, read: true } : n))
      );
      setUnreadNotifCount((prev) => Math.max(0, prev - 1));
      try {
        await notificationApi.markRead(item.id);
      } catch {
        // Bỏ qua lỗi mạng tạm thời
      }
    }
    if (item.actionUrl) {
      navigate(item.actionUrl);
    }
  }, [navigate]);

  const handleMarkAllNotificationsRead = useCallback(async () => {
    if (unreadNotifCount <= 0) return;
    setWorkflowNotifications((prev) => prev.map((n) => ({ ...n, read: true })));
    setUnreadNotifCount(0);
    try {
      await notificationApi.markAllRead();
    } catch {
      // Bỏ qua lỗi mạng tạm thời
    }
  }, [unreadNotifCount]);

  const loadWorkflowNotifications = useCallback(async (showWelcomeToast = false) => {
    if (!currentUserId) return;
    try {
      const feed = await notificationApi.list(30);
      const items = Array.isArray(feed?.items) ? feed.items : [];
      const unread = typeof feed?.unreadCount === 'number' ? feed.unreadCount : 0;
      setWorkflowNotifications(items);
      setUnreadNotifCount(unread);

      if (showWelcomeToast && unread > 0) {
        const welcomeKey = `wf_notif_welcome_${currentUserId}`;
        if (!sessionStorage.getItem(welcomeKey)) {
          sessionStorage.setItem(welcomeKey, '1');
          const latestUnread = items.find((n) => !n.read) || items[0];
          const toastKey = `wf-welcome-${currentUserId}`;
          notify.info({
            key: toastKey,
            message: `Bạn có ${unread} thông báo nghiệp vụ chưa đọc`,
            description: latestUnread
              ? `${latestUnread.title}: ${latestUnread.message}`
              : 'Mở biểu tượng chuông trên thanh tiêu đề để xem chi tiết.',
            placement: 'topRight',
            duration: 7,
            btn: latestUnread?.actionUrl ? (
              <button
                type="button"
                onClick={() => {
                  notify.destroy(toastKey);
                  handleNotificationClick(latestUnread);
                }}
                className="rounded-md bg-indigo-600 px-2.5 py-1 text-xs font-semibold text-white hover:bg-indigo-700"
              >
                Mở ngay
              </button>
            ) : undefined,
          });
        }
      }
    } catch {
      // Bỏ qua lỗi mạng tạm thời
    }
  }, [currentUserId, notify, handleNotificationClick]);

  useEffect(() => {
    loadWorkflowNotifications(true);
  }, [loadWorkflowNotifications]);

  useEffect(() => {
    if (!currentUserId && !canReceiveLeaveNotifications && !canReceiveRemoteNotifications) return undefined;
    const client = new Client({
      webSocketFactory: () => new SockJS('/ws-attendance'),
      reconnectDelay: 5000,
      heartbeatIncoming: 4000,
      heartbeatOutgoing: 4000,
      onConnect: () => {
        if (canReceiveLeaveNotifications) {
          client.subscribe('/topic/leaves', (message) => {
            const payload = parseWsNotification(message.body, UI_MESSAGES.realtime.leaveTitle);
            if (payload?.description) {
              notify.info({ message: payload.title, description: payload.description, placement: 'topRight', duration: 5 });
            }
          });
        }
        if (canReceiveRemoteNotifications) {
          client.subscribe('/topic/remote-checkins', (message) => {
            const payload = parseWsNotification(message.body, UI_MESSAGES.realtime.remoteCheckInTitle);
            if (payload?.description) {
              notify.info({ message: payload.title, description: payload.description, placement: 'topRight', duration: 5 });
            }
          });
        }
        if (currentUserId) {
          client.subscribe(`/topic/workflow-notifications/${currentUserId}`, (message) => {
            try {
              const item = JSON.parse(message.body);
              if (!item || !item.title) return;
              setWorkflowNotifications((prev) => {
                if (item.id && prev.some((n) => n.id === item.id)) return prev;
                return [item, ...prev].slice(0, 50);
              });
              setUnreadNotifCount((prev) => prev + 1);
              const severity = String(item.severity || 'INFO').toUpperCase();
              const method = severity === 'SUCCESS'
                ? 'success'
                : severity === 'WARNING'
                  ? 'warning'
                  : 'info';
              const toastKey = `wf-live-${item.id || Date.now()}`;
              notify[method]({
                key: toastKey,
                message: item.title,
                description: item.message,
                placement: 'topRight',
                duration: 7,
                btn: item.actionUrl ? (
                  <button
                    type="button"
                    onClick={() => {
                      notify.destroy(toastKey);
                      handleNotificationClick(item);
                    }}
                    className="rounded-md bg-indigo-600 px-2.5 py-1 text-xs font-semibold text-white hover:bg-indigo-700"
                  >
                    Mở ngay
                  </button>
                ) : undefined,
              });
            } catch {
              // Bỏ qua frame không hợp lệ
            }
          });
        }
      },
    });
    client.activate();
    return () => { client.deactivate(); };
  }, [currentUserId, canReceiveLeaveNotifications, canReceiveRemoteNotifications, notify, handleNotificationClick]);

  const notificationPopoverContent = (
    <div className="w-80 sm:w-96">
      <div className="flex items-center justify-between border-b border-slate-100 pb-2.5">
        <div className="flex items-center gap-2">
          <span className="text-sm font-bold text-slate-900">Thông báo nghiệp vụ</span>
          {unreadNotifCount > 0 && (
            <span className="rounded-full bg-rose-50 px-2 py-0.5 text-[11px] font-semibold text-rose-600">
              {unreadNotifCount} chưa đọc
            </span>
          )}
        </div>
        <button
          type="button"
          onClick={handleMarkAllNotificationsRead}
          disabled={unreadNotifCount === 0}
          className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs font-medium text-indigo-600 transition hover:bg-indigo-50 disabled:cursor-not-allowed disabled:opacity-40"
        >
          <CheckCheck size={14} />
          <span>Đọc tất cả</span>
        </button>
      </div>
      <div className="mt-2 max-h-96 space-y-1.5 overflow-y-auto pr-0.5">
        {workflowNotifications.length === 0 ? (
          <div className="py-8 text-center text-xs text-slate-400">
            Chưa có thông báo nghiệp vụ nào.
          </div>
        ) : (
          workflowNotifications.map((item) => {
            const moduleLabel = NOTIFICATION_MODULE_LABELS[item.module] || 'Hệ thống';
            const severityBadge = item.severity === 'WARNING'
              ? 'bg-amber-50 text-amber-700 border-amber-200'
              : item.severity === 'SUCCESS'
                ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                : item.severity === 'HIGH'
                  ? 'bg-rose-50 text-rose-700 border-rose-200'
                  : 'bg-slate-50 text-slate-600 border-slate-200';
            return (
              <button
                key={item.id || `${item.eventType}-${item.createdAt}`}
                type="button"
                onClick={() => handleNotificationClick(item)}
                className={`block w-full rounded-xl border p-2.5 text-left transition ${
                  item.read
                    ? 'border-slate-100 bg-white hover:bg-slate-50'
                    : 'border-indigo-100 bg-indigo-50/40 hover:bg-indigo-50/80'
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="flex min-w-0 items-center gap-1.5">
                    {!item.read && (
                      <span className="h-2 w-2 shrink-0 rounded-full bg-indigo-600" />
                    )}
                    <span className={`inline-flex shrink-0 rounded border px-1.5 py-0.5 text-[10px] font-semibold ${severityBadge}`}>
                      {moduleLabel}
                    </span>
                  </div>
                  <span className="shrink-0 text-[10px] text-slate-400">
                    {formatNotificationTime(item.createdAt)}
                  </span>
                </div>
                <div className="mt-1 text-xs font-semibold text-slate-900">
                  {item.title}
                </div>
                <div className="mt-0.5 line-clamp-2 text-[11px] leading-relaxed text-slate-600">
                  {item.message}
                </div>
                {item.actionUrl && (
                  <div className="mt-1.5 inline-flex items-center gap-1 text-[11px] font-medium text-indigo-600">
                    <span>Mở màn hình xử lý</span>
                    <ExternalLink size={11} />
                  </div>
                )}
              </button>
            );
          })
        )}
      </div>
    </div>
  );

  const handleDomainClick = (domainId) => {
    setFlyoutDomainId((cur) => (cur === domainId ? null : domainId));
    setMobileOpenDomainId((cur) => (cur === domainId ? null : domainId));
  };

  return (
    <div className="flex h-dvh max-h-dvh w-full overflow-hidden bg-slate-100">
      {notificationHolder}
      {sidebarOpen && (
        <button
          type="button"
          aria-label="Đóng menu"
          onClick={() => setSidebarOpen(false)}
          className="fixed inset-0 z-40 bg-slate-950/50 lg:hidden"
        />
      )}

      {/* Backdrop mờ đóng Flyout eOffice trên desktop */}
      {activeFlyoutDomain && (
        <div
          aria-hidden="true"
          onClick={() => setFlyoutDomainId(null)}
          className="fixed inset-0 z-40 hidden bg-slate-950/15 lg:block"
        />
      )}

      {/* Sidebar chính siêu gọn theo 5 Domain nghiệp vụ */}
      <aside className={`fixed inset-y-0 left-0 z-50 flex w-64 flex-col bg-slate-900 text-white transition-transform lg:static lg:z-50 lg:shrink-0 lg:translate-x-0 ${sidebarOpen ? 'translate-x-0' : '-translate-x-full'}`}>
        <div className="flex h-14 shrink-0 items-center gap-3 border-b border-slate-800 px-4">
          <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-indigo-600">
            <Camera size={18} />
          </div>
          <div className="min-w-0 flex-1">
            <div className="truncate text-sm font-bold">Chấm Công AI</div>
            <div className="truncate text-[11px] text-slate-400">Không gian làm việc</div>
          </div>
          <button
            type="button"
            aria-label="Đóng menu"
            onClick={() => setSidebarOpen(false)}
            className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-800 lg:hidden"
          >
            <X size={18} />
          </button>
        </div>

        <nav ref={domainNavRef} aria-label="Phân hệ nghiệp vụ" className="flex-1 space-y-1.5 overflow-y-auto px-3 py-3">
          {visibleDomains.map((domain) => {
            const DomainIcon = domainIcons[domain.id] || LayoutDashboard;
            const isActiveDomain = domain.id === activeDomainId;
            const isFlyoutOpen = domain.id === flyoutDomainId;
            const isMobileOpen = domain.id === mobileOpenDomainId;

            return (
              <div key={domain.id}>
                <button
                  type="button"
                  aria-expanded={isFlyoutOpen || isMobileOpen}
                  onClick={() => handleDomainClick(domain.id)}
                  className={`flex w-full items-center justify-between gap-2.5 rounded-xl px-3.5 py-2.5 text-left text-sm font-semibold transition ${
                    isFlyoutOpen
                      ? 'bg-indigo-600 text-white shadow-sm'
                      : isActiveDomain
                      ? 'bg-slate-800 text-white ring-1 ring-indigo-500/50'
                      : 'text-slate-300 hover:bg-slate-800/80 hover:text-white'
                  }`}
                >
                  <div className="flex min-w-0 items-center gap-3">
                    <DomainIcon size={17} className="shrink-0" />
                    <span className="truncate">{domain.label}</span>
                  </div>
                  <div className="flex shrink-0 items-center gap-1.5">
                    <span className={`rounded-full px-1.5 py-0.5 text-[10px] font-semibold ${
                      isFlyoutOpen ? 'bg-indigo-500/70 text-white' : 'bg-slate-800 text-slate-400'
                    }`}>
                      {domain.routes.length}
                    </span>
                    <ChevronRight
                      size={15}
                      className={`hidden transition-transform lg:block ${isFlyoutOpen ? 'translate-x-0.5 text-white' : 'text-slate-500'}`}
                    />
                    <ChevronDown
                      size={15}
                      className={`transition-transform lg:hidden ${isMobileOpen ? 'rotate-180' : ''}`}
                    />
                  </div>
                </button>

                {/* Mobile inline fallback */}
                {isMobileOpen && (
                  <div className="mt-1 space-y-1 pl-3 lg:hidden">
                    {domain.routes.map((entry) => {
                      const Icon = entry.portal === 'employee' && entry.slug === 'dashboard' ? Camera : (icons[entry.slug] || LayoutDashboard);
                      return (
                        <NavLink
                          key={entry.path}
                          to={entry.path}
                          end
                          onClick={() => setSidebarOpen(false)}
                          className={({ isActive }) =>
                            `flex items-center gap-2.5 rounded-lg px-3 py-2 text-xs font-medium transition ${
                              isActive ? 'bg-indigo-600 text-white' : 'text-slate-300 hover:bg-slate-800 hover:text-white'
                            }`
                          }
                        >
                          <Icon size={15} className="shrink-0" />
                          <span className="truncate">{entry.label}</span>
                        </NavLink>
                      );
                    })}
                  </div>
                )}
              </div>
            );
          })}
        </nav>

        <div className="shrink-0 border-t border-slate-800 bg-slate-950/60 p-3">
          <div className="mb-2.5 flex items-center gap-2.5">
            {user?.avatarPath ? (
              <img src={user.avatarPath} alt="Ảnh đại diện" className="h-9 w-9 shrink-0 rounded-full border border-slate-700 object-cover" />
            ) : (
              <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-slate-700 text-slate-300">
                <UserRound size={18} />
              </div>
            )}
            <div className="min-w-0 flex-1">
              <div className="truncate text-xs font-semibold text-white" title={user?.fullName}>
                {user?.fullName || 'Người dùng'}
              </div>
              <div className="truncate text-[11px] text-slate-400" title={roleDisplayName}>
                {roleDisplayName}
              </div>
            </div>
          </div>
          <div className="flex gap-1.5">
            <button
              type="button"
              onClick={() => navigate('/change-password')}
              className="flex flex-1 items-center justify-center gap-1.5 rounded-lg bg-slate-800 px-2.5 py-1.5 text-xs font-medium text-slate-200 transition hover:bg-slate-700"
            >
              <KeyRound size={13} />
              <span>Đổi mật khẩu</span>
            </button>
            <button
              type="button"
              aria-label="Đăng xuất"
              title="Đăng xuất"
              onClick={logout}
              className="flex items-center justify-center rounded-lg bg-red-900/40 px-2.5 py-1.5 text-red-300 transition hover:bg-red-800/60"
            >
              <LogOut size={15} />
            </button>
          </div>
        </div>
      </aside>

      {/* Panel Flyout xổ ngang kiểu eOffice (Desktop) */}
      {activeFlyoutDomain && (
        <div
          ref={flyoutRef}
          role="dialog"
          aria-label={`Menu phân hệ ${activeFlyoutDomain.label}`}
          className="fixed inset-y-0 left-64 z-50 hidden w-72 flex-col border-r border-slate-200 bg-white shadow-2xl lg:flex"
        >
          <div className="flex h-14 shrink-0 items-center justify-between border-b border-slate-100 px-5">
            <div className="min-w-0">
              <div className="truncate text-sm font-bold text-slate-900">{activeFlyoutDomain.label}</div>
              <div className="truncate text-[11px] text-slate-500">{activeFlyoutDomain.description}</div>
            </div>
            <button
              type="button"
              aria-label="Đóng bảng"
              onClick={() => setFlyoutDomainId(null)}
              className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
            >
              <X size={16} />
            </button>
          </div>
          <div className="flex-1 space-y-5 overflow-y-auto p-4">
            {activeFlyoutDomain.sections.map((sec) => (
              <div key={sec.title}>
                {activeFlyoutDomain.sections.length > 1 && (
                  <div className="mb-1.5 px-2.5 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
                    {sec.title}
                  </div>
                )}
                <div className="space-y-1">
                  {sec.routes.map((entry) => {
                    const Icon = entry.portal === 'employee' && entry.slug === 'dashboard' ? Camera : (icons[entry.slug] || LayoutDashboard);
                    return (
                      <NavLink
                        key={entry.path}
                        to={entry.path}
                        end
                        onClick={() => setFlyoutDomainId(null)}
                        className={({ isActive }) =>
                          `flex items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium transition ${
                            isActive
                              ? 'bg-indigo-50 text-indigo-700 font-semibold'
                              : 'text-slate-700 hover:bg-slate-100 hover:text-slate-900'
                          }`
                        }
                      >
                        <Icon size={17} className="shrink-0" />
                        <span className="truncate" title={entry.label}>{entry.label}</span>
                      </NavLink>
                    );
                  })}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-14 shrink-0 items-center justify-between gap-3 border-b border-slate-200 bg-white px-4 shadow-sm sm:px-6">
          <div className="flex min-w-0 items-center gap-2.5">
            <button
              type="button"
              aria-label="Mở menu"
              onClick={() => setSidebarOpen(true)}
              className="rounded-lg p-2 text-slate-600 hover:bg-slate-100 lg:hidden"
            >
              <Menu size={20} />
            </button>
            {activeDomainMeta && (
              <>
                <span className="hidden truncate text-xs font-medium text-slate-400 sm:inline">
                  {activeDomainMeta.label}
                </span>
                <ChevronRight size={14} className="hidden shrink-0 text-slate-300 sm:inline" />
              </>
            )}
            <h1 className="truncate text-sm font-bold text-slate-900 sm:text-base">{pageTitle}</h1>
          </div>
          <div className="flex shrink-0 items-center gap-2">
            <Popover
              content={notificationPopoverContent}
              trigger="click"
              placement="bottomRight"
              open={notifPopoverOpen}
              onOpenChange={(open) => {
                setNotifPopoverOpen(open);
                if (open) {
                  loadWorkflowNotifications(false);
                }
              }}
            >
              <button
                type="button"
                aria-label="Thông báo nghiệp vụ"
                title="Thông báo nghiệp vụ"
                className="relative flex h-9 w-9 cursor-pointer items-center justify-center rounded-xl border border-slate-200 bg-white text-slate-600 transition hover:border-indigo-200 hover:bg-indigo-50 hover:text-indigo-600"
              >
                <Bell size={18} />
                {unreadNotifCount > 0 && (
                  <span className="absolute -top-1 -right-1 flex h-5 min-w-5 items-center justify-center rounded-full border-2 border-white bg-rose-500 px-1 text-[10px] font-bold text-white">
                    {unreadNotifCount > 99 ? '99+' : unreadNotifCount}
                  </span>
                )}
              </button>
            </Popover>
          </div>
        </header>
        <main className="min-h-0 flex-1 overflow-y-auto overflow-x-hidden">
          <div className="mx-auto w-full max-w-7xl p-4 sm:p-6">
            <Outlet />
          </div>
        </main>
      </div>
      <ChatbotWidget />
    </div>
  );
};
