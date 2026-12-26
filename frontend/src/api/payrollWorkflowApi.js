import axiosClient from './axiosClient';

export const payrollWorkflowApi = {
  getPeriod: (month, year) => axiosClient.get('/payroll/workflow/periods', { params: { month, year } }),
  getMyPayslips: (month, year) => axiosClient.get('/payroll/workflow/my/payslips', { params: { month, year } }),
  getMyPayslipDetail: (lineId) => axiosClient.get(`/payroll/workflow/my/payslips/${lineId}/detail`),
  getMyRevisionPayslipDetail: (revisionId) => axiosClient.get(`/payroll/workflow/my/revisions/${revisionId}/detail`),
  getLines: (revisionId) => axiosClient.get(`/payroll/workflow/revisions/${revisionId}/lines`),
  getLineDetail: (revisionId, lineId) => axiosClient.get(`/payroll/workflow/revisions/${revisionId}/lines/${lineId}/detail`),
  calculate: (payload) => axiosClient.post('/payroll/workflow/calculate', payload),
  verify: (revisionId) => axiosClient.post(`/payroll/workflow/revisions/${revisionId}/verify`),
  rejectByChecker: (revisionId, payload) => axiosClient.post(`/payroll/workflow/revisions/${revisionId}/checker-reject`, payload),
  confirmByHr: (revisionId) => axiosClient.post(`/payroll/workflow/revisions/${revisionId}/hr-confirm`),
  rejectByHr: (revisionId, payload) => axiosClient.post(`/payroll/workflow/revisions/${revisionId}/hr-reject`, payload),
  approve: (revisionId) => axiosClient.post(`/payroll/workflow/revisions/${revisionId}/approve`),
  rejectByApprover: (revisionId, payload) => axiosClient.post(`/payroll/workflow/revisions/${revisionId}/approver-reject`, payload),
};
