import axiosClient from './axiosClient';

export const notificationApi = {
  list: (limit = 30) => axiosClient.get('/notifications', { params: { limit } }),
  markRead: (id) => axiosClient.put(`/notifications/${id}/read`),
  markAllRead: () => axiosClient.put('/notifications/read-all'),
  getPendingReminders: () => axiosClient.get('/notifications/pending-reminders'),
};
