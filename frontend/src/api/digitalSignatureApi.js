import axiosClient from './axiosClient';

export const digitalSignatureApi = {
  /**
   * Khởi tạo hoặc tái tạo cặp khóa PKI RSA-2048 cho doanh nghiệp
   */
  generateKeys: (params) =>
    axiosClient.post('/digital-signature/generate-keys', null, { params }),

  /**
   * Lấy Public Key X.509 PEM của doanh nghiệp
   */
  getPublicKey: () =>
    axiosClient.get('/digital-signature/public-key'),

  /**
   * Ký số Lệnh chi lương bằng Private Key RSA-2048
   */
  signPayroll: (data) =>
    axiosClient.post('/digital-signature/sign-payroll', data),

  /**
   * Lấy thông tin Lệnh chi và Chữ ký số của kỳ lương (theo periodId hoặc month & year)
   */
  getPayrollOrder: (monthOrParams, maybeYear) => {
    if (typeof monthOrParams === 'object' && monthOrParams !== null) {
      return axiosClient.get('/digital-signature/payroll-order', { params: monthOrParams });
    }
    if (maybeYear !== undefined) {
      return axiosClient.get('/digital-signature/payroll-order', {
        params: { month: monthOrParams, year: maybeYear },
      });
    }
    return axiosClient.get('/digital-signature/payroll-order', {
      params: { periodId: monthOrParams },
    });
  },

  /**
   * Xác thực tính hợp lệ và toàn vẹn của Chữ ký số Lệnh chi
   */
  verifyOrder: (data) =>
    axiosClient.post('/digital-signature/verify', data),
};

export default digitalSignatureApi;
