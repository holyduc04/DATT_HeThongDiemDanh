import axiosClient from './axiosClient';

export const metadataApi = {
  // 1. Tham số cấu hình hệ thống tập trung (System Metadata)
  getAllMetadata: () => axiosClient.get('/metadata'),
  getGroupedMetadata: () => axiosClient.get('/metadata/grouped'),
  getMetadataByGroup: (group) => axiosClient.get(`/metadata/group/${group}`),
  getMetadataByKey: (key) => axiosClient.get(`/metadata/${key}`),
  updateMetadata: (configKey, configValue, options = {}) =>
    axiosClient.put('/metadata', { configKey, configValue, ...options }),
  bulkUpdateMetadata: (configs) =>
    axiosClient.put('/metadata/bulk', { configs }),

  // 2. Chức danh & Vị trí công việc (Job Titles)
  getAllJobTitles: (activeOnly = false) =>
    axiosClient.get('/job-titles', { params: { activeOnly } }),
  getJobTitleById: (id) => axiosClient.get(`/job-titles/${id}`),
  createJobTitle: (data) => axiosClient.post('/job-titles', data),
  updateJobTitle: (id, data) => axiosClient.put(`/job-titles/${id}`, data),
  deleteJobTitle: (id) => axiosClient.delete(`/job-titles/${id}`),

  // 3. Lịch ngày nghỉ Lễ / Tết (Public Holidays)
  getAllHolidays: (activeOnly = false) =>
    axiosClient.get('/public-holidays', { params: { activeOnly } }),
  getHolidayById: (id) => axiosClient.get(`/public-holidays/${id}`),
  createHoliday: (data) => axiosClient.post('/public-holidays', data),
  updateHoliday: (id, data) => axiosClient.put(`/public-holidays/${id}`, data),
  deleteHoliday: (id) => axiosClient.delete(`/public-holidays/${id}`),

  // 4. Chính sách loại nghỉ phép (Leave Types)
  getAllLeaveTypes: (activeOnly = false) =>
    axiosClient.get('/leave-types', { params: { activeOnly } }),
  getLeaveTypeById: (id) => axiosClient.get(`/leave-types/${id}`),
  createLeaveType: (data) => axiosClient.post('/leave-types', data),
  updateLeaveType: (id, data) => axiosClient.put(`/leave-types/${id}`, data),
  deleteLeaveType: (id) => axiosClient.delete(`/leave-types/${id}`),

  // 5. Ngày làm bù / Nghỉ hoán đổi (Working Day Overrides)
  getAllWorkingDayOverrides: () => axiosClient.get('/working-day-overrides'),
  upsertWorkingDayOverride: (data) => axiosClient.post('/working-day-overrides', data),
  deleteWorkingDayOverride: (id) => axiosClient.delete(`/working-day-overrides/${id}`),
};

export default metadataApi;
