import axiosClient from './axiosClient';

export const rbacApi = {
  // Lấy toàn bộ danh mục quyền hạt nhân trong hệ thống
  getAllPermissions: () => axiosClient.get('/permissions'),

  // Lấy danh sách vai trò phân quyền của doanh nghiệp hiện tại
  getRoles: () => axiosClient.get('/roles'),

  // Lấy chi tiết vai trò kèm danh sách quyền
  getRoleById: (id) => axiosClient.get(`/roles/${id}`),

  // Tạo vai trò mới
  createRole: (data) => axiosClient.post('/roles', data),

  // Cập nhật vai trò và danh sách quyền
  updateRole: (id, data) => axiosClient.put(`/roles/${id}`, data),

  // Xóa vai trò tùy chỉnh
  deleteRole: (id) => axiosClient.delete(`/roles/${id}`),

  // Phân vai trò cho người dùng
  assignUserRoles: (userId, roleIds, roleLevel) => axiosClient.post(`/users/${userId}/roles`, { userId, roleIds, roleLevel }),

  // Lấy danh sách quyền của chức danh
  getJobTitlePermissions: (jobTitleId) => axiosClient.get(`/job-titles/${jobTitleId}/permissions`),

  // Cập nhật danh sách quyền cho chức danh
  updateJobTitlePermissions: (jobTitleId, permissionCodes) => axiosClient.put(`/job-titles/${jobTitleId}/permissions`, permissionCodes),
};

export default rbacApi;
