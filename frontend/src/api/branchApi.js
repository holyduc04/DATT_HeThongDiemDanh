import axiosClient from './axiosClient';

export const branchApi = {
  // Lấy danh sách chi nhánh (activeOnly = true để chỉ lấy chi nhánh đang hoạt động)
  getAllBranches: (activeOnly = false) =>
    axiosClient.get('/branches', { params: { activeOnly } }),

  // Lấy chi tiết một chi nhánh theo ID
  getBranchById: (id) => axiosClient.get(`/branches/${id}`),

  // Lấy cây cơ cấu tổ chức phân cấp chi nhánh & đơn vị trực thuộc
  getBranchTree: () => axiosClient.get('/branches/tree'),

  // Lấy danh sách phòng ban trực thuộc chi nhánh
  getBranchDepartments: (id) => axiosClient.get(`/branches/${id}/departments`),

  // Tạo mới chi nhánh
  createBranch: (data) => axiosClient.post('/branches', data),

  // Cập nhật chi nhánh
  updateBranch: (id, data) => axiosClient.put(`/branches/${id}`, data),

  // Vô hiệu hóa chi nhánh
  deleteBranch: (id) => axiosClient.delete(`/branches/${id}`),
};

export default branchApi;
