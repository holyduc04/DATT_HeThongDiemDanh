import axiosClient from './axiosClient';

export const timesheetApi = {
  getPeriod: (month, year) => axiosClient.get('/timesheets/period', { params: { month, year } }),
  createPeriod: (month, year) => axiosClient.post('/timesheets/periods', null, { params: { month, year } }),
  getLines: (periodId) => axiosClient.get(`/timesheets/periods/${periodId}/lines`),
  getConfirmations: (periodId) => axiosClient.get(`/timesheets/periods/${periodId}/confirmations`),
  getDepartmentDraft: (periodId, departmentId) => axiosClient.get(`/timesheets/periods/${periodId}/departments/${departmentId}/draft`),
  confirmDepartment: (periodId, departmentId, note) => axiosClient.post(
    `/timesheets/periods/${periodId}/departments/${departmentId}/confirm`,
    note ? { note } : {},
  ),
  rejectDepartment: (periodId, departmentId, note) => axiosClient.post(`/timesheets/periods/${periodId}/departments/${departmentId}/reject`, { note }),
  lockCompany: (periodId, acknowledgeUnconfirmedDepartments = false) => axiosClient.post(
    `/timesheets/periods/${periodId}/lock`,
    null,
    { params: acknowledgeUnconfirmedDepartments ? { acknowledgeUnconfirmedDepartments: true } : {} },
  ),
  unlock: (periodId) => axiosClient.post(`/timesheets/periods/${periodId}/unlock`),
};
