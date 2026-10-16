package com.attendance.enums;

/** Kết quả xác minh khuôn mặt hoặc kiểm tra liveness từ dịch vụ AI. */
public enum FaceVerifyResult {
    MATCH, MISMATCH, NO_FACE, MULTI_FACE, OCCLUDED, SPOOF, AI_DOWN
}
