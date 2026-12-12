import axiosClient from './axiosClient';

export const chatbotApi = {
  chat: (payload) => axiosClient.post('/chatbot/chat', payload),
  history: (conversationId) => axiosClient.get(`/chatbot/conversations/${encodeURIComponent(conversationId)}/turns`),
  executeAction: (payload) => axiosClient.post('/chatbot/actions/execute', payload),
  getActionStatus: (jobId) => axiosClient.get(`/chatbot/actions/status/${jobId}`),
  cancelAction: (jobId, reason) => axiosClient.put(`/chatbot/actions/${jobId}/cancel`, reason ? { reason } : {}),
  peerConsent: (jobId, payload) => axiosClient.post(`/chatbot/actions/${jobId}/peer-consent`, payload),
};
