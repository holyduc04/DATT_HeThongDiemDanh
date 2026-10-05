import axiosClient from './axiosClient';

export const shiftApi = {
  getAllShifts: () => axiosClient.get('/shifts/all'),
  createShift: (shift) => axiosClient.post('/shifts/add', shift),
  updateShift: (id, shift) => axiosClient.put(`/shifts/update/${id}`, shift),
  deleteShift: (id) => axiosClient.delete(`/shifts/delete/${id}`),
};
