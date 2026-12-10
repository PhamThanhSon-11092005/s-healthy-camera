# Camera S-Healthy — hiện trạng 13/11/2026

Đã triển khai cấu hình camera mã hóa AES-256-GCM và backend streaming **RTSP/RTSPS → MediaMTX 1.15.4 → HLS fMP4 → proxy Spring Boot → browser**. Có demo có xác thực, quyền CAMERA_VIEW riêng cho từng camera và phiên xem ngắn hạn. Chưa có WebRTC hoặc AI.

Hướng dẫn chạy, môi trường, camera thật, demo, API, phân quyền, thời hạn phiên và bảo mật: [CAMERA_STREAMING.md](../guides/CAMERA_STREAMING.md).

File mới/sửa, database V8, kết quả H2/PostgreSQL, MediaMTX thật, RTSP giả lập và giới hạn: [CAMERA_STREAMING_REPORT.md](../reports/CAMERA_STREAMING_REPORT.md).

## Phạm vi đã làm

- CRUD cấu hình camera theo chủ tài khoản, kiểm tra cú pháp và mã hóa RTSP/credentials.
- Kiểm tra nguồn video đã lưu qua MediaMTX/HLS, lưu trạng thái và lỗi an toàn; IP phải nằm trong allowlist rõ ràng.
- Owner xem được; thành viên cần cả chia sẻ hồ sơ và CAMERA_VIEW do owner cấp. Thu hồi quyền có hiệu lực với request video tiếp theo; phiên cũ không phục hồi khi cấp lại.
- Phiên ngắn hạn, giới hạn đồng thời, hết hạn/dừng, chống truy cập chéo hồ sơ.
- Playlist/segment đều yêu cầu Bearer và stream token qua header; không public MediaMTX hoặc đưa RTSP/credentials ra browser.
- Player demo Chrome/Edge dùng hls.js cục bộ, có bắt đầu/dừng, loading, lỗi và retry giới hạn; MediaMTX kéo nguồn on-demand và tự thử kết nối lại.

Trường status trong response CRUD cũ giữ NOT_CONNECTED/DISABLED để tương thích. Trạng thái quan sát thực tế lấy từ GET /api/v1/cameras/{id}/status. Lưu cấu hình thành công không đồng nghĩa kết nối nguồn thành công.

## Kiểm chứng và phần còn lại

Đã kiểm tra RTSP giả lập bằng FFmpeg và MediaMTX thật, client Java đọc được playlist/segment. Chưa có camera vật lý để xác nhận thiết bị/codec cụ thể. Edge đã kiểm tra giao diện bằng API/player mô phỏng; chưa xác nhận decode camera thật trong browser. Docker Compose chưa chạy trên máy thực hiện vì không có Docker CLI.

Mạng camera ở nhà và backend ở máy chủ khác cần kết nối riêng/edge agent/VPN; địa chỉ LAN không tự truy cập được từ Internet. Chỉ cho phép egress MediaMTX tới các camera tin cậy, giữ Admin API trong mạng riêng. Không mặc định sở hữu thiết bị chỉ vì biết RTSP URL.

Giai đoạn sau: thử camera thật/codec/độ trễ; thiết kế worker AI nội bộ; đánh giá dấu hiệu té ngã/bất động; liên kết sự cố và bằng chứng; tích hợp push. Không tự kết luận bệnh từ hình ảnh, không tự đo huyết áp/nhịp tim/nhiệt độ bằng camera, không tự coi mất hình là an toàn. Không ghi hình liên tục trong đợt này.