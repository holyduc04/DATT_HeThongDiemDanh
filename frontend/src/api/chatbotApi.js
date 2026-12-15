import axiosClient from './axiosClient';

export const chatbotApi = {
  chat: (payload) => axiosClient.post('/chatbot/chat', payload),
  history: (conversationId) => axiosClient.get(`/chatbot/conversations/${encodeURIComponent(conversationId)}/turns`),
  executeAction: (payload) => axiosClient.post('/chatbot/actions/execute', payload),
  getActionStatus: (jobId) => axiosClient.get(`/chatbot/actions/status/${jobId}`),
  cancelAction: (jobId, reason) => axiosClient.put(`/chatbot/actions/${jobId}/cancel`, reason ? { reason } : {}),
  peerConsent: (jobId, payload) => axiosClient.post(`/chatbot/actions/${jobId}/peer-consent`, payload),
  getHandoffInbox: (status = 'PENDING') => axiosClient.get('/chatbot/handoffs/inbox', { params: { status } }),
  getHandoffSent: () => axiosClient.get('/chatbot/handoffs/sent'),
  getHandoffUpdates: () => axiosClient.get('/chatbot/handoffs/updates'),
  ackHandoff: (id) => axiosClient.post(`/chatbot/handoffs/${id}/ack`),
  applyHandoff: (id, note) => axiosClient.post(`/chatbot/handoffs/${id}/apply`, note ? { note } : {}),
  resolveHandoff: (id, note) => axiosClient.post(`/chatbot/handoffs/${id}/resolve`, note ? { note } : {}),
  rejectHandoff: (id, note) => axiosClient.post(`/chatbot/handoffs/${id}/reject`, note ? { note } : {}),
};
