import axiosClient from './axiosClient';

/**
 * API Client dành cho Quản trị Doanh nghiệp (Multi-Tenant Management)
 * Tương ứng OpenAPI: /api/v1/system/tenants
 */
export const tenantManagementApi = {
  // Lấy danh sách doanh nghiệp (phân trang & tìm kiếm)
  getAllTenants: (params = {}) =>
    axiosClient.get('/system/tenants', { params }),

  // Lấy chi tiết doanh nghiệp theo ID (kèm thông tin Admin ban đầu)
  getTenantById: (id) =>
    axiosClient.get(`/system/tenants/${id}`),

  // Khởi tạo doanh nghiệp mới cùng tài khoản Tenant Admin
  createTenant: (data) =>
    axiosClient.post('/system/tenants', data),

  // Cập nhật trạng thái hoạt động của doanh nghiệp (ACTIVE / LOCKED / INACTIVE)
  updateTenantStatus: (id, status) =>
    axiosClient.put(`/system/tenants/${id}/status`, { status }, { params: { status } }),

  // Cập nhật thông tin doanh nghiệp (Tên doanh nghiệp)
  updateTenant: (id, data) =>
    axiosClient.put(`/system/tenants/${id}`, data),
};

export default tenantManagementApi;
