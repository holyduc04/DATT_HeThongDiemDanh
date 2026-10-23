import axiosClient from './axiosClient';

export const timesheetApi = {
  getPeriod: (month, year) => axiosClient.get('/timesheets/period', { params: { month, year } }),
  getLines: (periodId) => axiosClient.get(`/timesheets/periods/${periodId}/lines`),
  getConfirmations: (periodId) => axiosClient.get(`/timesheets/periods/${periodId}/confirmations`),
  confirmDepartment: (periodId, departmentId) => axiosClient.post(`/timesheets/periods/${periodId}/departments/${departmentId}/confirm`),
  rejectDepartment: (periodId, departmentId) => axiosClient.post(`/timesheets/periods/${periodId}/departments/${departmentId}/reject`),
  lockCompany: (periodId) => axiosClient.post(`/timesheets/periods/${periodId}/lock`),
  unlock: (periodId) => axiosClient.post(`/timesheets/periods/${periodId}/unlock`),
};
