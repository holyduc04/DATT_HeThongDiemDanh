import axiosClient from './axiosClient';

export const chatbotApi = {
  chat: (payload) => axiosClient.post('/chatbot/chat', payload),
  history: (conversationId) => axiosClient.get(`/chatbot/conversations/${encodeURIComponent(conversationId)}/turns`),
  executeAction: (payload) => axiosClient.post('/v1/chatbot/actions/execute', payload),
  getActionStatus: (jobId) => axiosClient.get(`/v1/chatbot/actions/status/${jobId}`),
  peerConsent: (jobId, payload) => axiosClient.post(`/v1/chatbot/actions/${jobId}/peer-consent`, payload),
};
