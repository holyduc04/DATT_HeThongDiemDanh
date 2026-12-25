import axiosClient from './axiosClient';

export const timesheetApi = {
  getPeriod: (month, year) => axiosClient.get('/timesheets/period', { params: { month, year } }),
  createPeriod: (month, year) => axiosClient.post('/timesheets/periods', null, { params: { month, year } }),
  getLines: (periodId) => axiosClient.get(`/timesheets/periods/${periodId}/lines`),
  getConfirmations: (periodId) => axiosClient.get(`/timesheets/periods/${periodId}/confirmations`),
  getDepartmentDraft: (periodId, departmentId, cutoffDate) => axiosClient.get(
    `/timesheets/periods/${periodId}/departments/${departmentId}/draft`,
    { params: cutoffDate ? { cutoffDate } : {} },
  ),
  confirmDepartment: (periodId, departmentId, note, cutoffDate) => axiosClient.post(
    `/timesheets/periods/${periodId}/departments/${departmentId}/confirm`,
    {
      ...(note ? { note } : {}),
      ...(cutoffDate ? { cutoffDate } : {}),
    },
  ),
  rejectDepartment: (periodId, departmentId, note) => axiosClient.post(`/timesheets/periods/${periodId}/departments/${departmentId}/reject`, { note }),
  lockCompany: (periodId, acknowledgeUnconfirmedDepartments = false, cutoffDate) => axiosClient.post(
    `/timesheets/periods/${periodId}/lock`,
    null,
    {
      params: {
        ...(acknowledgeUnconfirmedDepartments ? { acknowledgeUnconfirmedDepartments: true } : {}),
        ...(cutoffDate ? { cutoffDate } : {}),
      },
    },
  ),
  unlock: (periodId) => axiosClient.post(`/timesheets/periods/${periodId}/unlock`),
};
