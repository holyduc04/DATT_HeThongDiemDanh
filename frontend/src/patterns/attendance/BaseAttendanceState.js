/**
 * BaseAttendanceState (Abstract Class)
 * Lớp trừu tượng định nghĩa hợp đồng (contract) cho toàn bộ các trạng thái điểm danh
 * tuân thủ State Pattern (Gang of Four).
 */
export class BaseAttendanceState {
  constructor(name) {
    if (new.target === BaseAttendanceState) {
      throw new TypeError('Không thể khởi tạo trực tiếp BaseAttendanceState (Lớp trừu tượng).');
    }
    this.name = name;
  }

  /**
   * Camera webcam có cần được kích hoạt ở trạng thái này không?
   * @returns {boolean}
   */
  isCameraActive() {
    return false;
  }

  /**
   * Cho phép thực hiện hành động Check-in vào ca không?
   * @returns {boolean}
   */
  canCheckIn() {
    return false;
  }

  /**
   * Cho phép thực hiện hành động Check-out tan ca không?
   * @returns {boolean}
   */
  canCheckOut() {
    return false;
  }

  /**
   * Cho phép nộp đơn điểm danh làm việc từ xa (Remote) không?
   * @returns {boolean}
   */
  canSubmitRemote() {
    return false;
  }

  /**
   * Cho phép thực hiện Check-out từ xa (khi đang trong ca VP hoặc đang làm/chờ duyệt từ xa) không?
   * @returns {boolean}
   */
  canSubmitRemoteCheckOut() {
    return false;
  }

  /**
   * Tiêu đề hiển thị của nút hành động chính
   * @returns {string}
   */
  getActionTitle() {
    return '';
  }

  /**
   * Thông tin badge hiển thị trạng thái
   * @returns {{ label: string, colorClass: string }}
   */
  getBadgeInfo() {
    return {
      label: 'Chưa xác định',
      colorClass: 'bg-slate-100 text-slate-700 border-slate-200',
    };
  }

  /**
   * Gợi ý thao tác dành cho người dùng
   * @returns {string}
   */
  getGuidanceText() {
    return '';
  }

  /**
   * Render khối giao diện chính (Hero Section) tương ứng với trạng thái
   * @param {Object} context - Đối tượng AttendanceContext điều phối
   * @param {Object} handlers - Các hàm xử lý (handleVerify, handleRemote, etc.)
   * @returns {JSX.Element}
   */
  renderHero(context, handlers) {
    throw new Error(`Phương thức renderHero() chưa được cài đặt ở lớp cụ thể ${this.name}`);
  }
}
