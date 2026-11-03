# Luồng xác thực khuôn mặt single-pass

```mermaid
sequenceDiagram
    participant U as Người dùng
    participant F as FaceCamera
    participant B as CheckInController
    participant A as AI /api/v1/verify
    participant P as PAD + FaceEmbedder

    U->>F: Chụp buffer 3 frame
    F->>B: frames + GPS
    B->>B: Kiểm tra frame khác nhau
    B->>A: Xác thực từng frame
    A->>A: Detect đúng 1 mặt
    A->>A: Cho phép khẩu trang/kính, ghi điểm occlusion
    A->>P: MiniFASNetV2 + Random Forest + embedding
    P-->>A: live/spoof + distance
    A-->>B: MATCH/MISMATCH/SPOOF/OCCLUDED
    B->>B: Majority vote toàn bộ buffer
    B-->>F: Kết quả tiếng Việt
```
