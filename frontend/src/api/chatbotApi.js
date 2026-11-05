import axiosClient from './axiosClient';

export const chatbotApi = {
  chat: (payload) => axiosClient.post('/chatbot/chat', payload),
};
