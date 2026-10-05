import axiosClient from './axiosClient';

export const scheduleApi = {
  getSchedules: (startDate, endDate) =>
    axiosClient.get('/schedules', { params: { startDate, endDate } }),
  saveSchedule: (scheduleData) => axiosClient.post('/schedules', scheduleData),
  deleteSchedule: (id) => axiosClient.delete(`/schedules/${id}`),
};
