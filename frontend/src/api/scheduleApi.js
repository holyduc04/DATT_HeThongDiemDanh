import axiosClient from './axiosClient';

export const scheduleApi = {
  getSchedules: (startDate, endDate) =>
    axiosClient.get('/schedules', { params: { startDate, endDate } }),
  saveSchedule: (scheduleData, idempotencyKey) =>
    axiosClient.post('/schedules', scheduleData, {
      headers: idempotencyKey ? { 'X-Idempotency-Key': idempotencyKey } : {},
    }),
  deleteSchedule: (id) => axiosClient.delete(`/schedules/${id}`),
};
