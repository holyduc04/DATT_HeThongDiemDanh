import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowUpRight, BellRing, ChevronDown, ChevronUp, MessageCircle, Minus, RotateCcw, Send, Sparkles, X } from 'lucide-react';
import { App } from 'antd';
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { chatbotApi } from '../../api/chatbotApi';
import { notificationApi } from '../../api/notificationApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import { ActionDraftCard } from './ActionDraftCard';
import { SupportHandoffPanel } from './SupportHandoffPanel';

const QUICK_PROMPTS = [
  'Tôi còn việc gì cần xử lý không?',
  'Đi muộn 5 phút có bị phạt tiền không?',
  'Cách tính lương làm thêm giờ (OT)?',
  'Quy định thời gian linh hoạt đầu giờ công ty?',
];

export const ChatbotWidget = () => {
  const { user } = useAuth();
  const navigate = useNavigate();
  const { notification } = App.useApp();
  const currentUserId = user?.id || localStorage.getItem('user_id');
  const storageKey = `chatbot_conversation_${currentUserId || 'unknown'}`;
  const [isOpen, setIsOpen] = useState(false);
  const [activeTab, setActiveTab] = useState('chat'); // 'chat' | 'support'
  const [pendingHandoffs, setPendingHandoffs] = useState([]);
  const [unseenUpdates, setUnseenUpdates] = useState([]);
  const [pendingReminders, setPendingReminders] = useState([]);
  const [remindersExpanded, setRemindersExpanded] = useState(true);
  const [actionJobUpdates, setActionJobUpdates] = useState({});
  const jobMetaRef = useRef({});
  const finalizedJobsRef = useRef(new Set());
  const [messages, setMessages] = useState([
    {
      id: 'welcome',
      sender: 'bot',
      text: 'Xin chào! Bạn có thắc mắc gì về chấm công, linh hoạt đầu giờ đi muộn, làm thêm giờ (OT) hay quy chế công ty không?',
      timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
    },
  ]);
  const [input, setInput] = useState('');
  const [loading, setLoading] = useState(false);
  const [conversationId, setConversationId] = useState(() => localStorage.getItem(storageKey));
  const messagesEndRef = useRef(null);
  const inputRef = useRef(null);
  const conversationGenerationRef = useRef(0);

  const loadPendingHandoffs = useCallback(async () => {
    if (!currentUserId) return;
    try {
      const [inboxData, updatesData, remindersData] = await Promise.all([
        chatbotApi.getHandoffInbox('PENDING').catch(() => null),
        chatbotApi.getHandoffUpdates().catch(() => null),
        notificationApi.getPendingReminders().catch(() => null),
      ]);
      if (inboxData) {
        setPendingHandoffs(Array.isArray(inboxData?.items) ? inboxData.items : []);
      }
      if (Array.isArray(updatesData)) {
        setUnseenUpdates(updatesData);
      }
      if (remindersData) {
        setPendingReminders(Array.isArray(remindersData?.items) ? remindersData.items : []);
      }
    } catch {
      // Bỏ qua lỗi mạng tạm thời khi tải inbox hỗ trợ
    }
  }, [currentUserId]);

  useEffect(() => {
    loadPendingHandoffs();
  }, [loadPendingHandoffs]);

  useEffect(() => {
    if (isOpen) {
      loadPendingHandoffs();
    }
  }, [isOpen, loadPendingHandoffs]);

  const applyFinalJobOutcome = useCallback((jobId, status, errorMessage, fallbackTitle) => {
    if (!jobId || (status !== 'COMPLETED' && status !== 'FAILED')) return;
    if (finalizedJobsRef.current.has(jobId)) return;
    finalizedJobsRef.current.add(jobId);

    setActionJobUpdates((prev) => ({
      ...prev,
      [jobId]: { status, errorMessage },
    }));

    const meta = jobMetaRef.current[jobId] || {};
    const title = meta.title || fallbackTitle || 'yêu cầu của bạn';
    const isSuccess = status === 'COMPLETED';
    const replyText = (() => {
      if (!isSuccess) {
        return `Yêu cầu "${title}" chưa thể thực hiện: ${errorMessage || 'Có lỗi xảy ra khi thực thi.'}`;
      }
      if (meta.kind === 'SUPPORT_HANDOFF') {
        return 'Đã chuyển yêu cầu hỗ trợ tới người phụ trách thành công (đang chờ xử lý). Khi có phản hồi hoặc cập nhật, mình sẽ thông báo ngay cho bạn.';
      }
      if (meta.kind === 'APPROVAL_REQUEST') {
        return `Đã gửi "${title}" tới người duyệt thành công và đang chờ phê duyệt.`;
      }
      return `Đã hoàn tất "${title}" thành công.`;
    })();

    if (isSuccess) {
      notification.success({
        message: meta.kind === 'SUPPORT_HANDOFF'
          ? 'Trợ lý: Đã chuyển yêu cầu hỗ trợ'
          : meta.kind === 'APPROVAL_REQUEST'
            ? 'Trợ lý: Đã gửi đơn chờ duyệt'
            : 'Trợ lý: Đã hoàn tất',
        description: replyText,
        placement: 'topRight',
        duration: 5,
      });
    } else {
      notification.error({
        message: 'Trợ lý: Chưa thể xử lý yêu cầu',
        description: replyText,
        placement: 'topRight',
        duration: 7,
      });
    }

    setMessages((prev) => [
      ...prev,
      {
        id: `bot-job-${jobId}-${status}`,
        sender: 'bot',
        text: replyText,
        timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      },
    ]);
  }, [notification]);

  useEffect(() => {
    if (!currentUserId) return undefined;
    const client = new Client({
      webSocketFactory: () => new SockJS('/ws-attendance'),
      reconnectDelay: 5000,
      heartbeatIncoming: 4000,
      heartbeatOutgoing: 4000,
      onConnect: () => {
        client.subscribe(`/topic/actions/${currentUserId}`, (frame) => {
          try {
            const evt = JSON.parse(frame.body);
            if (!evt?.jobId) return;
            if (evt.event === 'ACTION_COMPLETED' || evt.status === 'COMPLETED') {
              applyFinalJobOutcome(evt.jobId, 'COMPLETED', null, evt.actionTitle);
            } else if (evt.event === 'ACTION_FAILED' || evt.status === 'FAILED') {
              applyFinalJobOutcome(evt.jobId, 'FAILED', evt.errorMessage, evt.actionTitle);
            }
          } catch {
            // Bỏ qua frame không hợp lệ
          }
        });
        client.subscribe(`/topic/chatbot-handoffs/user/${currentUserId}`, (frame) => {
          try {
            const evt = JSON.parse(frame.body);
            const handoff = evt?.handoff;
            if (!handoff) return;

            if (evt.eventType === 'HANDOFF_CREATED') {
              setPendingHandoffs((prev) => {
                if (prev.some((i) => i.id === handoff.id)) return prev;
                return [handoff, ...prev];
              });
              notification.info({
                message: `Trợ lý AI: Yêu cầu hỗ trợ từ ${handoff.requesterName}`,
                description: `${handoff.targetFieldLabel}: ${handoff.summary}`,
                placement: 'topRight',
                duration: 6,
              });
            } else if (evt.eventType === 'HANDOFF_UPDATED') {
              setPendingHandoffs((prev) => prev.filter((i) => i.id !== handoff.id));
            } else if (evt.eventType === 'HANDOFF_RESOLVED') {
              const replyText = `Yêu cầu hỗ trợ "${handoff.targetFieldLabel}" của bạn đã được ${handoff.assigneeName} xử lý xong.${handoff.resolutionNote ? ` ${handoff.resolutionNote}` : ''}`;
              setUnseenUpdates((prev) => (prev.some((i) => i.id === handoff.id) ? prev : [handoff, ...prev]));
              notification.success({
                message: 'Trợ lý AI: Yêu cầu hỗ trợ đã hoàn tất',
                description: replyText,
                placement: 'topRight',
                duration: 6,
              });
              setMessages((prev) => [
                ...prev,
                {
                  id: `handoff-res-${handoff.id}-${Date.now()}`,
                  sender: 'bot',
                  text: replyText,
                  timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
                },
              ]);
            } else if (evt.eventType === 'HANDOFF_REJECTED') {
              const replyText = `${handoff.assigneeName} đã phản hồi yêu cầu "${handoff.targetFieldLabel}" của bạn: ${handoff.resolutionNote || 'Cần bổ sung thêm thông tin đối chiếu.'}`;
              setUnseenUpdates((prev) => (prev.some((i) => i.id === handoff.id) ? prev : [handoff, ...prev]));
              notification.warning({
                message: 'Trợ lý AI: Phản hồi yêu cầu hỗ trợ',
                description: replyText,
                placement: 'topRight',
                duration: 7,
              });
              setMessages((prev) => [
                ...prev,
                {
                  id: `handoff-rej-${handoff.id}-${Date.now()}`,
                  sender: 'bot',
                  text: replyText,
                  timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
                },
              ]);
            }
          } catch {
            // Bỏ qua frame không hợp lệ
          }
        });
        client.subscribe(`/topic/workflow-notifications/${currentUserId}`, () => {
          loadPendingHandoffs();
        });
      },
    });
    client.activate();
    return () => {
      client.deactivate();
    };
  }, [currentUserId, notification, applyFinalJobOutcome, loadPendingHandoffs]);

  const handleHandoffResolved = (handoffId) => {
    setPendingHandoffs((prev) => prev.filter((item) => item.id !== handoffId));
  };

  const handleUpdateAcked = (handoffId) => {
    setUnseenUpdates((prev) => prev.filter((item) => item.id !== handoffId));
  };

  const handleDraftSubmitted = (jobData, submittedDraft) => {
    const label = submittedDraft?.title || 'yêu cầu của bạn';
    const jobId = jobData?.id;
    const actionType = submittedDraft?.actionType || '';
    const isHandoff = actionType === 'CREATE_SUPPORT_HANDOFF'
      || (actionType === 'MANAGE_PROFILE_OR_SUPPORT'
        && submittedDraft?.payload?.executionKind === 'SUPPORT_HANDOFF');
    const isApprovalRequest = [
      'CREATE_LEAVE_REQUEST',
      'CREATE_OVERTIME_REQUEST',
      'CREATE_SHIFT_CHANGE_REQUEST',
      'CREATE_ATTENDANCE_EXPLANATION',
      'CREATE_SALARY_ADVANCE_REQUEST',
    ].includes(actionType);
    const kind = isHandoff ? 'SUPPORT_HANDOFF' : isApprovalRequest ? 'APPROVAL_REQUEST' : 'DIRECT';
    if (jobId) {
      jobMetaRef.current[jobId] = { title: label, kind };
    }
    const ackText = isHandoff
      ? 'Đang chuyển yêu cầu hỗ trợ tới người phụ trách...'
      : isApprovalRequest
        ? `Đang gửi "${label}" tới người duyệt...`
        : `Đã tiếp nhận "${label}" và đang xử lý...`;
    setMessages((prev) => [
      ...prev,
      {
        id: `bot-ack-${jobId || Date.now()}`,
        sender: 'bot',
        text: ackText,
        timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      },
    ]);
    // Fallback đồng bộ trạng thái nếu WebSocket tạm gián đoạn
    if (jobId) {
      window.setTimeout(async () => {
        if (finalizedJobsRef.current.has(jobId)) return;
        try {
          const statusData = await chatbotApi.getActionStatus(jobId);
          if (statusData?.status === 'COMPLETED' || statusData?.status === 'FAILED') {
            applyFinalJobOutcome(jobId, statusData.status, statusData.errorMessage, label);
          }
        } catch {
          // Bỏ qua lỗi kiểm tra dự phòng
        }
      }, 3500);
    }
  };

  const supportAlerts = pendingHandoffs.length + unseenUpdates.length;
  const totalAlerts = supportAlerts + pendingReminders.length;

  const scrollToBottom = () => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  };

  useEffect(() => {
    if (isOpen && activeTab === 'chat') {
      scrollToBottom();
      inputRef.current?.focus();
    }
  }, [messages, isOpen, activeTab]);

  useEffect(() => {
    if (!conversationId) return undefined;
    let cancelled = false;
    chatbotApi.history(conversationId).then((turns) => {
      if (cancelled) return;
      const restored = turns.flatMap((turn, index) => {
        const timestamp = new Date(turn.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
        return [
          { id: `history-user-${index}`, sender: 'user', text: turn.userMessage, timestamp },
          { id: `history-bot-${index}`, sender: 'bot', text: turn.botReply, timestamp },
        ];
      });
      setMessages((current) => current.length === 1 ? [...current, ...restored] : current);
    }).catch((error) => {
      if (!cancelled && [403, 404].includes(error?.response?.status)) {
        localStorage.removeItem(storageKey);
        setConversationId(null);
      }
    });
    return () => { cancelled = true; };
  }, []);

  const handleSend = async (textToSend) => {
    const query = (textToSend || input).trim();
    if (!query || loading) return;
    const generation = conversationGenerationRef.current;

    const userMessage = {
      id: `user-${Date.now()}`,
      sender: 'user',
      text: query,
      timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
    };

    setMessages((prev) => [...prev, userMessage]);
    setInput('');
    setLoading(true);

    try {
      const res = await chatbotApi.chat({
        message: query,
        conversationId: conversationId || undefined,
      });

      if (generation !== conversationGenerationRef.current) return;

      if (res?.conversationId) {
        setConversationId(res.conversationId);
        localStorage.setItem(storageKey, res.conversationId);
      }

      const botMessage = {
        id: `bot-${Date.now()}`,
        sender: 'bot',
        text: res?.reply || 'Xin lỗi, hiện tại tôi chưa tìm thấy thông tin phù hợp.',
        relevantArticles: res?.relevantArticles || [],
        actionDraft: res?.actionDraft || null,
        fallbackTriggered: res?.fallbackTriggered || false,
        timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      };

      setMessages((prev) => [...prev, botMessage]);
    } catch (err) {
      if (generation !== conversationGenerationRef.current) return;
      const errorMessage = {
        id: `err-${Date.now()}`,
        sender: 'bot',
        text: getErrorMessage(err, UI_MESSAGES.chatbot.sendFailed),
        timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      };
      setMessages((prev) => [...prev, errorMessage]);
    } finally {
      if (generation === conversationGenerationRef.current) setLoading(false);
    }
  };

  const handleKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSend();
    }
  };

  const handleReset = () => {
    conversationGenerationRef.current += 1;
    localStorage.removeItem(storageKey);
    setConversationId(null);
    setLoading(false);
    setMessages([
      {
        id: 'welcome-reset',
        sender: 'bot',
        text: 'Cuộc trò chuyện mới đã bắt đầu. Bạn có câu hỏi nào cần giải đáp không?',
        timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
      },
    ]);
  };

  return (
    <>
      {/* 1. Nút tròn nổi góc dưới phải */}
      {!isOpen && (
        <button
          type="button"
          aria-label="Mở cửa sổ chat hỗ trợ"
          onClick={() => setIsOpen(true)}
          className="fixed bottom-5 right-5 z-50 flex h-14 w-14 cursor-pointer items-center justify-center rounded-full bg-gradient-to-tr from-indigo-600 to-blue-500 text-white shadow-xl shadow-indigo-600/30 transition-all duration-200 hover:scale-105 hover:shadow-2xl hover:shadow-indigo-600/40 focus:outline-none"
        >
          <MessageCircle size={28} className="fill-white/10" />
          {/* Badge số yêu cầu hỗ trợ / phản hồi chờ xử lý hoặc chấm xanh online */}
          {totalAlerts > 0 ? (
            <span className="absolute -top-1 -right-1 flex h-5 min-w-5 items-center justify-center rounded-full border-2 border-white bg-rose-500 px-1 text-[10px] font-bold text-white shadow-xs">
              {totalAlerts > 9 ? '9+' : totalAlerts}
            </span>
          ) : (
            <span className="absolute top-1 right-1 flex h-3.5 w-3.5">
              <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-emerald-400 opacity-75" />
              <span className="relative inline-flex h-3.5 w-3.5 rounded-full border-2 border-white bg-emerald-500" />
            </span>
          )}
        </button>
      )}

      {/* 2. Cửa sổ chat gọn phẳng (đóng là thu thẳng về nút tròn) */}
      {isOpen && (
        <div className="fixed bottom-0 right-0 z-50 flex h-[540px] w-full flex-col overflow-hidden border border-slate-200 bg-white shadow-2xl transition-all duration-200 ease-out sm:bottom-5 sm:right-5 sm:h-[520px] sm:w-[380px] sm:rounded-2xl">
          {/* Header */}
          <div className="flex h-13 shrink-0 items-center justify-between border-b border-slate-100 bg-white px-3.5">
            <div className="flex items-center gap-2.5">
              <div className="relative flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-gradient-to-tr from-indigo-600 to-blue-500 text-white shadow-xs">
                <Sparkles size={16} />
                <span className="absolute -bottom-0.5 -right-0.5 h-2.5 w-2.5 rounded-full border-2 border-white bg-emerald-500" />
              </div>
              <div className="flex flex-col">
                <span className="text-xs font-semibold text-slate-800">Trợ lý</span>
                <span className="text-[11px] text-emerald-600">Đang hoạt động</span>
              </div>
            </div>

            <div className="flex items-center gap-0.5 text-slate-400">
              {activeTab === 'chat' && (
                <button
                  type="button"
                  aria-label="Làm mới đoạn chat"
                  title="Bắt đầu hội thoại mới"
                  onClick={handleReset}
                  className="rounded-lg p-1.5 hover:bg-slate-100 hover:text-slate-600"
                >
                  <RotateCcw size={15} />
                </button>
              )}
              <button
                type="button"
                aria-label="Thu nhỏ về biểu tượng tròn"
                title="Thu nhỏ"
                onClick={() => setIsOpen(false)}
                className="rounded-lg p-1.5 hover:bg-slate-100 hover:text-slate-600"
              >
                <Minus size={16} />
              </button>
              <button
                type="button"
                aria-label="Đóng cửa sổ chat"
                title="Đóng"
                onClick={() => setIsOpen(false)}
                className="rounded-lg p-1.5 hover:bg-slate-100 hover:text-slate-600"
              >
                <X size={16} />
              </button>
            </div>
          </div>

          {/* 2 Tab phẳng: Trò chuyện | Hỗ trợ */}
          <div className="grid grid-cols-2 border-b border-slate-100 bg-white px-2 pt-1 text-xs">
            <button
              type="button"
              onClick={() => setActiveTab('chat')}
              className={`py-2 font-semibold border-b-2 transition ${
                activeTab === 'chat'
                  ? 'border-indigo-600 text-indigo-600'
                  : 'border-transparent text-slate-500 hover:text-slate-700'
              }`}
            >
              Trò chuyện
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('support')}
              className={`py-2 font-semibold border-b-2 transition ${
                activeTab === 'support'
                  ? 'border-indigo-600 text-indigo-600'
                  : 'border-transparent text-slate-500 hover:text-slate-700'
              }`}
            >
              Hỗ trợ{supportAlerts > 0 ? ` (${supportAlerts})` : ''}
            </button>
          </div>

          {activeTab === 'support' ? (
            <SupportHandoffPanel
              items={pendingHandoffs}
              updates={unseenUpdates}
              onHandled={handleHandoffResolved}
              onAcked={handleUpdateAcked}
            />
          ) : (
            <>
              <div className="flex-1 space-y-3 overflow-y-auto p-3.5 bg-slate-50/50">
                {/* Thẻ nhắc việc nghiệp vụ chủ động (đồng bộ theo DB & quyền thực tế) */}
                {pendingReminders.length > 0 && (
                  <div className="rounded-xl border border-amber-200 bg-amber-50/80 p-2.5 shadow-2xs">
                    <button
                      type="button"
                      onClick={() => setRemindersExpanded((prev) => !prev)}
                      className="flex w-full items-center justify-between gap-2 text-left"
                    >
                      <div className="flex items-center gap-1.5 text-xs font-bold text-amber-900">
                        <BellRing size={14} className="shrink-0 text-amber-600" />
                        <span>Nhắc việc nghiệp vụ ({pendingReminders.length})</span>
                      </div>
                      <span className="text-amber-700">
                        {remindersExpanded ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
                      </span>
                    </button>
                    {remindersExpanded && (
                      <div className="mt-2 space-y-1.5">
                        {pendingReminders.slice(0, 5).map((item, idx) => (
                          <div
                            key={`${item.code}-${item.entityId || idx}`}
                            className="rounded-lg border border-amber-200/80 bg-white p-2 shadow-2xs"
                          >
                            <div className="text-xs font-semibold text-slate-900">{item.title}</div>
                            <div className="mt-0.5 text-[11px] leading-snug text-slate-600">{item.message}</div>
                            {item.actionUrl && (
                              <button
                                type="button"
                                onClick={() => {
                                  navigate(item.actionUrl);
                                  setIsOpen(false);
                                }}
                                className="mt-1.5 inline-flex items-center gap-1 rounded-md bg-indigo-50 px-2 py-0.5 text-[11px] font-semibold text-indigo-700 transition hover:bg-indigo-100"
                              >
                                <span>{item.actionLabel || 'Xử lý ngay'}</span>
                                <ArrowUpRight size={12} />
                              </button>
                            )}
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                )}

                {/* Gợi ý câu hỏi nhanh (Quick Prompts) */}
                {messages.length <= 1 && (
                  <div className="space-y-1.5 py-1">
                    <p className="text-[11px] font-medium text-slate-400 uppercase tracking-wider px-1">
                      Gợi ý câu hỏi
                    </p>
                    <div className="flex flex-wrap gap-1.5">
                      {QUICK_PROMPTS.map((prompt) => (
                        <button
                          key={prompt}
                          type="button"
                          onClick={() => handleSend(prompt)}
                          className="rounded-full border border-indigo-200 bg-white px-3 py-1 text-xs text-indigo-700 shadow-2xs hover:bg-indigo-50 hover:border-indigo-300 transition-colors text-left"
                        >
                          {prompt}
                        </button>
                      ))}
                    </div>
                  </div>
                )}

                {/* Danh sách tin nhắn */}
                {messages.map((msg) => {
                  const isUser = msg.sender === 'user';
                  return (
                    <div
                      key={msg.id}
                      className={`flex flex-col ${isUser ? 'items-end' : 'items-start'}`}
                    >
                      <div
                        className={`px-3.5 py-2.5 text-sm leading-relaxed ${
                          isUser
                            ? 'bg-indigo-600 text-white rounded-2xl rounded-br-xs max-w-[85%] shadow-xs whitespace-pre-wrap break-words'
                            : 'bg-white text-slate-800 rounded-2xl rounded-bl-xs border border-slate-200/80 max-w-[92%] shadow-xs'
                        }`}
                      >
                        <div className={isUser ? '' : 'whitespace-pre-wrap break-words'}>{msg.text}</div>

                        {/* Badges các điều khoản tham chiếu */}
                        {!isUser && msg.relevantArticles && msg.relevantArticles.length > 0 && (
                          <div className="mt-2.5 flex flex-wrap gap-1 border-t border-slate-100 pt-2">
                            {msg.relevantArticles.map((article, idx) => (
                              <span
                                key={idx}
                                className="inline-flex items-center rounded-md bg-indigo-50 px-2 py-0.5 text-[11px] font-medium text-indigo-700 border border-indigo-100"
                              >
                                {article}
                              </span>
                            ))}
                          </div>
                        )}
                        {!isUser && msg.actionDraft && (
                          <ActionDraftCard
                            draft={msg.actionDraft}
                            hideNote={Boolean(msg.actionDraft?.note && msg.text?.includes(msg.actionDraft.note.replace(/\*\*(.*?)\*\*/g, '$1')))}
                            jobUpdates={actionJobUpdates}
                            onSubmitted={handleDraftSubmitted}
                          />
                        )}
                      </div>
                      <span className="mt-1 px-1 text-[10px] text-slate-400">
                        {msg.timestamp}
                      </span>
                    </div>
                  );
                })}

                {/* Typing animation (3 chấm nhảy động kiểu Messenger) */}
                {loading && (
                  <div className="flex items-center gap-1.5 rounded-2xl rounded-bl-xs border border-slate-200/80 bg-white px-4 py-3 shadow-xs w-16">
                    <span className="h-1.5 w-1.5 animate-bounce rounded-full bg-slate-400" />
                    <span
                      className="h-1.5 w-1.5 animate-bounce rounded-full bg-slate-400"
                      style={{ animationDelay: '150ms' }}
                    />
                    <span
                      className="h-1.5 w-1.5 animate-bounce rounded-full bg-slate-400"
                      style={{ animationDelay: '300ms' }}
                    />
                  </div>
                )}
                <div ref={messagesEndRef} />
              </div>

              {/* Input Bar kiểu Facebook Messenger */}
              <div className="border-t border-slate-100 bg-white p-2.5">
                <div className="flex items-center gap-1.5 rounded-full bg-slate-100 px-3 py-1.5 focus-within:ring-2 focus-within:ring-indigo-500/20 focus-within:bg-white focus-within:border focus-within:border-indigo-400 transition-all">
                  <input
                    ref={inputRef}
                    type="text"
                    value={input}
                    onChange={(e) => setInput(e.target.value)}
                    onKeyDown={handleKeyDown}
                    placeholder="Nhập tin nhắn..."
                    disabled={loading}
                    className="flex-1 bg-transparent text-sm text-slate-800 placeholder-slate-400 outline-none disabled:opacity-50"
                  />
                  <button
                    type="button"
                    aria-label="Gửi tin nhắn"
                    onClick={() => handleSend()}
                    disabled={!input.trim() || loading}
                    className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-indigo-600 text-white transition hover:bg-indigo-700 disabled:opacity-30 disabled:hover:bg-indigo-600 cursor-pointer"
                  >
                    <Send size={14} className="ml-0.5" />
                  </button>
                </div>
              </div>
            </>
          )}
        </div>
      )}
    </>
  );
};
