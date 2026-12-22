import axiosClient from './axiosClient';

export const scheduleApi = {
  getSchedules: (startDate, endDate) =>
    axiosClient.get('/schedules', { params: { startDate, endDate } }),
  getMyCalendar: (startDate, endDate) =>
    axiosClient.get('/schedules/my-calendar', { params: { startDate, endDate } }),
  saveSchedule: (scheduleData, idempotencyKey) =>
    axiosClient.post('/schedules', scheduleData, {
      headers: idempotencyKey ? { 'X-Idempotency-Key': idempotencyKey } : {},
    }),
  deleteSchedule: (userId, scheduleDate, shiftId) =>
    axiosClient.delete('/schedules', { params: { userId, scheduleDate, shiftId } }),
  getAssignableDepartments: () => axiosClient.get('/schedules/assignable-departments'),
  getAssignableUsers: () => axiosClient.get('/schedules/assignable-users'),
  getCapacities: (departmentId) => axiosClient.get('/schedules/capacities', { params: { departmentId } }),
  setCapacity: (departmentId, shiftId, maxSlots) =>
    axiosClient.put(`/schedules/capacities/${departmentId}/${shiftId}`, { maxSlots }),
  getWorkingDayOverrides: () => axiosClient.get('/working-day-overrides'),
  saveWorkingDayOverride: (payload) => axiosClient.post('/working-day-overrides', payload),
  updateWorkingDayOverride: (id, payload) => axiosClient.put(`/working-day-overrides/${id}`, payload),
  deleteWorkingDayOverride: (id) => axiosClient.delete(`/working-day-overrides/${id}`),
};
