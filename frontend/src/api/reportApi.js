import axiosClient from './axiosClient';

export const reportApi = {
  getDashboardOverview: (params) => axiosClient.get('/reports/dashboard/overview', { params }),
  getDailyRecords: (params) => axiosClient.get('/reports/daily-records', { params }),
  getMonthlyStats: () => axiosClient.get('/reports/monthly-stats'),
  getMyStats: () => axiosClient.get('/reports/my-stats'),
  getPersonalHistory: (params) => axiosClient.get('/reports/personal-history', { params }),
  getMonthlyPayroll: (month, year) =>
    axiosClient.get('/reports/payroll', { params: { month, year } }),
  lockMonthlyPayroll: (month, year) =>
    axiosClient.post('/reports/payroll/lock', null, { params: { month, year } }),
  exportMonthlyPayroll: (month, year) =>
    axiosClient.get('/reports/payroll/export', {
      params: { month, year },
      responseType: 'blob',
    }),
  downloadReport: (params) =>
    axiosClient.get('/reports/download', {
      params,
      responseType: 'blob',
    }),
};
