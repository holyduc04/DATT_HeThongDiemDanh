import { AwaitingCheckInState } from './AwaitingCheckInState';
import { InShiftState } from './InShiftState';
import { ShiftCompletedState } from './ShiftCompletedState';
import { RemotePendingState } from './RemotePendingState';
import { RemotePendingCompletedState } from './RemotePendingCompletedState';
import { RemoteInShiftState } from './RemoteInShiftState';
import { RemoteCheckoutPendingState } from './RemoteCheckoutPendingState';

/**
 * AttendanceContext (State Pattern Coordinator)
 * Điều phối trạng thái điểm danh hiện tại và ủy quyền toàn bộ hành vi (delegation)
 * cho đối tượng State hiện thực.
 */
export class AttendanceContext {
  constructor(initialState, onStateChange = null) {
    this.state = initialState;
    this.onStateChange = onStateChange;
  }

  /**
   * Chuyển dịch sang trạng thái mới (State Transition)
   * @param {BaseAttendanceState} newState
   */
  transitionTo(newState) {
    this.state = newState;
    if (typeof this.onStateChange === 'function') {
      this.onStateChange(this.state);
    }
  }

  // --- Các phương thức ủy quyền (Delegation) - Không cần if-else ---

  getStateName() {
    return this.state.name;
  }

  isCameraActive() {
    return this.state.isCameraActive();
  }

  canCheckIn() {
    return this.state.canCheckIn();
  }

  canCheckOut() {
    return this.state.canCheckOut();
  }

  canSubmitRemote() {
    return this.state.canSubmitRemote();
  }

  canSubmitRemoteCheckOut() {
    return this.state.canSubmitRemoteCheckOut();
  }

  getActionTitle() {
    return this.state.getActionTitle();
  }

  getBadgeInfo() {
    return this.state.getBadgeInfo();
  }

  getGuidanceText() {
    return this.state.getGuidanceText();
  }

  renderHero(handlers) {
    return this.state.renderHero(this, handlers);
  }
}

/**
 * Factory Mapper khởi tạo State Object ban đầu từ dữ liệu Backend API
 * @param {Object} statusData
 * @param {Function} onStateChange
 * @returns {AttendanceContext}
 */
export function createAttendanceContext(statusData, onStateChange) {
  let initialState;

  // Ưu tiên đọc trực tiếp lifecycleState chuẩn từ Backend State Machine
  const lifecycle = statusData?.lifecycleState;
  if (lifecycle === 'REMOTE_CHECKOUT_PENDING' || statusData?.status === 'PENDING_REMOTE_CHECKOUT') {
    initialState = new RemoteCheckoutPendingState(statusData);
  } else if (lifecycle === 'REMOTE_PENDING_COMPLETED' || (statusData?.status === 'PENDING_REMOTE' && statusData?.checkedOut)) {
    initialState = new RemotePendingCompletedState(statusData);
  } else if (lifecycle === 'REMOTE_PENDING' || statusData?.status === 'PENDING_REMOTE') {
    initialState = new RemotePendingState(statusData);
  } else if (lifecycle === 'REMOTE_IN_SHIFT' || (statusData?.status === 'REMOTE' && !statusData?.checkedOut)) {
    initialState = new RemoteInShiftState(statusData);
  } else if (lifecycle === 'SHIFT_COMPLETED' || (statusData?.checkedIn && statusData?.checkedOut)) {
    initialState = new ShiftCompletedState(statusData);
  } else if (lifecycle === 'IN_SHIFT' || (statusData?.checkedIn && !statusData?.checkedOut)) {
    initialState = new InShiftState(statusData);
  } else {
    initialState = new AwaitingCheckInState(statusData);
  }

  return new AttendanceContext(initialState, onStateChange);
}
