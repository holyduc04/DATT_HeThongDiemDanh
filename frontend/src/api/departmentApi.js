import axiosClient from './axiosClient';

export const departmentApi = {
  // Lấy toàn bộ danh sách phòng ban (activeOnly = true để chỉ lấy phòng ban đang hoạt động, có thể lọc theo chi nhánh)
  getAllDepartments: (activeOnly = false, branchId = null) =>
    axiosClient.get('/departments', {
      params: {
        activeOnly,
        ...(branchId ? { branchId } : {}),
      },
    }),

  // Lấy chi tiết phòng ban theo ID
  getDepartmentById: (id) => axiosClient.get(`/departments/${id}`),

  // Lấy danh sách thành viên nhân sự trong phòng ban
  getDepartmentMembers: (id) => axiosClient.get(`/departments/${id}/members`),

  // Tạo mới phòng ban
  createDepartment: (data) => axiosClient.post('/departments', data),

  // Cập nhật thông tin phòng ban
  updateDepartment: (id, data) => axiosClient.put(`/departments/${id}`, data),

  // Vô hiệu hóa phòng ban
  deleteDepartment: (id) => axiosClient.delete(`/departments/${id}`),

  // Bổ nhiệm trưởng phòng ban
  assignManager: (id, userId) =>
    axiosClient.post(`/departments/${id}/assign-manager`, null, {
      params: { userId },
    }),

  // Miễn nhiệm / gỡ trưởng phòng ban
  unassignManager: (id) => axiosClient.delete(`/departments/${id}/manager`),
};

export default departmentApi;
