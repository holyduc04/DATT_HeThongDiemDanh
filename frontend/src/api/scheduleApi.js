import axiosClient from './axiosClient';

export const scheduleApi = {
  getSchedules: (startDate, endDate) =>
    axiosClient.get('/schedules', { params: { startDate, endDate } }),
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
};
