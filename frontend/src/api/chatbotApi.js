import axiosClient from './axiosClient';

export const chatbotApi = {
  chat: (payload) => axiosClient.post('/chatbot/chat', payload),
  history: (conversationId) => axiosClient.get(`/chatbot/conversations/${encodeURIComponent(conversationId)}/turns`),
};
