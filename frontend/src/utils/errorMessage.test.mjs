import test from 'node:test';
import assert from 'node:assert/strict';
import { getErrorMessage } from './errorMessage.js';

test('ưu tiên thông báo cụ thể từ ApiResponse và chi tiết field errors', () => {
  const valErr = {
    response: {
      status: 400,
      data: {
        code: 'VAL_001',
        message: 'Phạm vi dữ liệu không hợp lệ',
      },
    },
  };
  assert.equal(getErrorMessage(valErr, 'Lưu thất bại'), 'Phạm vi dữ liệu không hợp lệ');
  assert.ok(!getErrorMessage(valErr, 'Lưu thất bại').includes('không có quyền'));

  const fieldErr = {
    response: {
      status: 400,
      data: {
        code: 'VAL_001',
        message: 'Thiếu tham số bắt buộc',
        errors: { startDate: 'Vui lòng cung cấp giá trị' },
      },
    },
  };
  assert.equal(getErrorMessage(fieldErr), 'Thiếu tham số bắt buộc (Vui lòng cung cấp giá trị)');
});

test('tách bạch AUTH_002/403 với các lỗi 4xx khác và chặn chuỗi kỹ thuật Axios', () => {
  const forbidden = {
    message: 'Request failed with status code 403',
    response: { status: 403, data: {} },
  };
  assert.equal(getErrorMessage(forbidden, 'Fallback'), 'Bạn không có quyền thực hiện thao tác này.');

  const axios400 = {
    message: 'Request failed with status code 400',
    response: { status: 400, data: {} },
  };
  assert.equal(getErrorMessage(axios400, 'Không thể lưu biểu mẫu.'), 'Không thể lưu biểu mẫu.');

  const networkErr = { message: 'Network Error', request: {} };
  assert.equal(getErrorMessage(networkErr), 'Không thể kết nối tới máy chủ. Vui lòng kiểm tra mạng và thử lại.');

  const htmlErr = { response: { status: 502, data: '<html><body>502 Bad Gateway</body></html>' } };
  assert.equal(getErrorMessage(htmlErr), 'Máy chủ đang bận hoặc phản hồi lỗi (502). Vui lòng thử lại sau!');
});
