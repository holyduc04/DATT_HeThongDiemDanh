import axiosClient from './axiosClient';

export const compensationApi = {
  getEmployeeOptions: (permission) => axiosClient.get('/compensation/employees', { params: { permission } }),
  getInsuranceRules: () => axiosClient.get('/compensation/insurance-rules'),
  getRoleOptions: () => axiosClient.get('/compensation/role-options'),
  getRolePolicies: (params) => axiosClient.get('/compensation/role-policies', { params }),
  resolveRolePolicy: (params) => axiosClient.get('/compensation/role-policies/resolve', { params }),
  publishRolePolicy: (payload) => axiosClient.post('/compensation/role-policies', payload),
  getSalaryDecisions: (userId) => axiosClient.get(`/compensation/employees/${userId}/salary-decisions`),
  proposeSalary: (userId, payload) => axiosClient.post(`/compensation/employees/${userId}/salary-decisions`, payload),
  approveSalary: (id) => axiosClient.post(`/compensation/salary-decisions/${id}/approve`),
  getBranchWageRules: (branchId) => axiosClient.get(`/compensation/branches/${branchId}/wage-rules`),
  getInsuranceEnrollments: (userId) => axiosClient.get(`/compensation/employees/${userId}/insurance-enrollments`),
  publishInsuranceEnrollment: (userId, payload) => axiosClient.post(`/compensation/employees/${userId}/insurance-enrollments`, payload),
  getInsuranceDeclarations: (userId, year, month) => axiosClient.get(`/compensation/employees/${userId}/insurance-declarations`, { params: { year, month } }),
  publishInsuranceDeclaration: (userId, payload) => axiosClient.post(`/compensation/employees/${userId}/insurance-declarations`, payload),
  getOwnCompensation: () => axiosClient.get('/compensation/me'),
};
