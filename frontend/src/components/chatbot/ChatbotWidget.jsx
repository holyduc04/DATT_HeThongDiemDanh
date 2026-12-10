import React, { useEffect, useRef, useState } from 'react';
import { MessageCircle, Minus, RotateCcw, Send, Sparkles, X } from 'lucide-react';
import { chatbotApi } from '../../api/chatbotApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { ActionDraftCard } from './ActionDraftCard';

const QUICK_PROMPTS = [
  'Đi muộn 5 phút có bị phạt tiền không?',
  'Cách tính lương làm thêm giờ (OT)?',
  'Quên chấm công thì phải làm sao?',
  'Quy định thời gian linh hoạt đầu giờ công ty?',
];

export const ChatbotWidget = () => {
  const storageKey = `chatbot_conversation_${localStorage.getItem('user_id') || 'unknown'}`;
  const [isOpen, setIsOpen] = useState(false);
  const [isMinimized, setIsMinimized] = useState(false);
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

  const scrollToBottom = () => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  };

  useEffect(() => {
    if (isOpen && !isMinimized) {
      scrollToBottom();
      inputRef.current?.focus();
    }
  }, [messages, isOpen, isMinimized]);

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
      {/* 1. Nút Chat Head nổi kiểu Facebook Messenger */}
      {!isOpen && (
        <button
          type="button"
          aria-label="Mở cửa sổ chat hỗ trợ"
          onClick={() => {
            setIsOpen(true);
            setIsMinimized(false);
          }}
          className="fixed bottom-5 right-5 z-50 flex h-14 w-14 cursor-pointer items-center justify-center rounded-full bg-gradient-to-tr from-indigo-600 to-blue-500 text-white shadow-xl shadow-indigo-600/30 transition-all duration-200 hover:scale-105 hover:shadow-2xl hover:shadow-indigo-600/40 focus:outline-none"
        >
          <MessageCircle size={28} className="fill-white/10" />
          {/* Chấm xanh báo online */}
          <span className="absolute top-1 right-1 flex h-3.5 w-3.5">
            <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-emerald-400 opacity-75" />
            <span className="relative inline-flex h-3.5 w-3.5 rounded-full border-2 border-white bg-emerald-500" />
          </span>
        </button>
      )}

      {/* 2. Cửa sổ chat kiểu Facebook Messenger Tab */}
      {isOpen && (
        <div
          className={`fixed z-50 flex flex-col overflow-hidden bg-white shadow-2xl transition-all duration-200 ease-out sm:rounded-2xl border border-slate-200 ${
            isMinimized
              ? 'bottom-5 right-5 h-14 w-72 rounded-2xl cursor-pointer'
              : 'bottom-0 right-0 h-[520px] w-full sm:bottom-5 sm:right-5 sm:h-[500px] sm:w-[380px]'
          }`}
        >
          {/* Header tối giản kiểu Facebook Messenger */}
          <div
            className="flex h-14 shrink-0 items-center justify-between border-b border-slate-100 bg-white px-3.5 shadow-xs"
            onClick={() => isMinimized && setIsMinimized(false)}
          >
            <div className="flex items-center gap-2.5">
              <div className="relative flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-gradient-to-tr from-indigo-600 to-blue-500 text-white shadow-xs">
                <Sparkles size={18} />
                <span className="absolute -bottom-0.5 -right-0.5 h-3 w-3 rounded-full border-2 border-white bg-emerald-500" />
              </div>
              <div className="flex flex-col">
                <span className="text-xs font-semibold text-slate-800">Trợ lý</span>
                <span className="text-[11px] text-emerald-600 flex items-center gap-1">
                  Đang hoạt động
                </span>
              </div>
            </div>

            <div className="flex items-center gap-0.5 text-slate-400">
              <button
                type="button"
                aria-label="Làm mới đoạn chat"
                title="Bắt đầu hội thoại mới"
                onClick={(e) => {
                  e.stopPropagation();
                  handleReset();
                }}
                className="rounded-lg p-1.5 hover:bg-slate-100 hover:text-slate-600"
              >
                <RotateCcw size={15} />
              </button>
              <button
                type="button"
                aria-label="Thu nhỏ"
                title="Thu nhỏ"
                onClick={(e) => {
                  e.stopPropagation();
                  setIsMinimized(!isMinimized);
                }}
                className="rounded-lg p-1.5 hover:bg-slate-100 hover:text-slate-600"
              >
                <Minus size={16} />
              </button>
              <button
                type="button"
                aria-label="Đóng"
                title="Đóng chat"
                onClick={(e) => {
                  e.stopPropagation();
                  setIsOpen(false);
                }}
                className="rounded-lg p-1.5 hover:bg-slate-100 hover:text-slate-600"
              >
                <X size={16} />
              </button>
            </div>
          </div>

          {/* Body chat khi không thu nhỏ */}
          {!isMinimized && (
            <>
              <div className="flex-1 space-y-3 overflow-y-auto p-3.5 bg-slate-50/50">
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
                            ? 'bg-indigo-600 text-white rounded-2xl rounded-br-xs max-w-[85%] shadow-xs'
                            : 'bg-white text-slate-800 rounded-2xl rounded-bl-xs border border-slate-200/80 max-w-[88%] shadow-xs whitespace-pre-wrap'
                        }`}
                      >
                        {msg.text}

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
                          <ActionDraftCard draft={msg.actionDraft} onSubmitted={scrollToBottom} />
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
