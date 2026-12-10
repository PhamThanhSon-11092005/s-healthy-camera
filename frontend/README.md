# S-Healthy trên web

Dashboard sử dụng thiết kế trong `project.zip`. Giao diện xác thực hỗ trợ chuyển giữa đăng nhập và đăng ký, hiện/ẩn mật khẩu và gửi dữ liệu tới Spring Boot. Xem [đối chiếu frontend và backend](../docs/reports/DOI_CHIEU_FRONTEND_BACKEND.md) để biết các luồng đã nối API và phần còn thiếu.

## Chạy trên máy phát triển

Yêu cầu Node.js 22.12 trở lên, Spring Boot đang chạy và MediaMTX hoạt động để xem video. Xem [hướng dẫn camera](../docs/guides/CAMERA_STREAMING.md) để khởi động MediaMTX và backend.

```powershell
cd frontend
npm install
npm run build
npm run dev
```

Mở [http://127.0.0.1:5174](http://127.0.0.1:5174) và đăng nhập bằng tài khoản S-Healthy. Dev server chuyển tiếp `/api` tới `http://127.0.0.1:8080`. Khi backend dùng cổng khác, đặt `SHEALTHY_BACKEND_URL` trước khi chạy Vite. Dùng `npm ci` để cài đúng phiên bản trong lockfile. Nếu PowerShell chặn `npm.ps1`, dùng `npm.cmd` với cùng tham số.

Bản build tĩnh nằm trong `dist/`. Khi triển khai, phục vụ thư mục này cùng origin với đường dẫn `/api/` được reverse proxy tới Spring Boot.

## Camera gia đình và nhận diện người thân

1. Vào **Camera → Thêm camera**, nhập nguồn RTSP/RTSPS rồi lưu. Chọn một camera đang bật trong danh sách để mở **Camera trực tiếp**. Để người thân xem cùng, nhập email đã đăng ký của họ trong **Quyền xem camera**.
2. Vào **Hồ sơ người thân**, chọn hồ sơ bạn quản lý và mở mục **Đăng ký nhận diện người thân**. Tải 1–3 ảnh rõ mặt của người đã đồng ý. Trình duyệt tạo mẫu từ ảnh và backend lưu mẫu đã mã hóa.
3. Màn hình **Camera trực tiếp** tự nhận diện người thân và hiển thị điểm cơ thể khi có dữ liệu đồng bộ. Tên hiện trên khung khuôn mặt và trong mục **Trong khung hình**. Người được cấp quyền camera chỉ thấy tên của những hồ sơ cũng được chia sẻ với họ.
4. **Danh sách camera** phát bản xem trước của các camera đang bật. Khi chuyển sang mục khác, khung xem ẩn và phiên phát tiếp tục. Bấm **Dừng xem** trên thẻ hoặc trong màn hình chi tiết để kết thúc phiên xem của camera đó.
5. Trong **Liên hệ khẩn cấp**, chủ hồ sơ ghi nhận đồng ý nhận cuộc gọi AI, thứ tự ưu tiên và phạm vi dùng dự phòng khi chưa xác định. Trang **Cảnh báo AI** hiển thị xác nhận qua điện thoại riêng với kết quả kiểm tra người thân.

Khi chuyển sang mục khác trong web, camera tiếp tục phát trong khung nhỏ. Nếu đóng tab rồi quay lại đăng nhập cùng tài khoản trên cùng trình duyệt, web tự mở lại màn hình và camera đã chọn. Nút **Dừng xem** ghi nhớ lựa chọn dừng. Bấm **Xem trực tiếp** để bật lại.

Camera thuộc tài khoản quản lý. Migration V9 chuyển camera đã khai báo sang phạm vi này, giữ nguồn và quyền xem hợp lệ đã cấp. Khi xóa hồ sơ, mẫu nhận diện của hồ sơ đó bị xóa và camera gia đình tiếp tục hoạt động. Mô hình và trọng số được phục vụ bởi bản web. Nhận diện chạy trong phiên xem, xử lý ảnh đăng ký và khung hình trong trình duyệt, rồi gửi mẫu đặc trưng tới backend để so khớp. Tính năng này chưa phân tích video khi không có phiên xem.

## Kết nối API

| Màn hình | API Spring Boot |
| --- | --- |
| Đăng ký, đăng nhập và đăng xuất | `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/logout`. Đăng ký thành công mở lại biểu mẫu đăng nhập với email đã điền sẵn. |
| Hồ sơ, địa chỉ và chia sẻ | Danh sách và CRUD hồ sơ tại `/api/v1/profiles`. Địa chỉ và chia sẻ theo hồ sơ tại `/address` và `/caregivers`. |
| Camera | `GET /api/v1/cameras/viewable`, `GET /api/v1/cameras/{id}/status`, `POST /api/v1/cameras/{id}/check-connection` cho chủ camera |
| Video | `POST /api/v1/cameras/{id}/stream-sessions`, HLS theo đường dẫn trả về, `DELETE /api/v1/cameras/{id}/stream-sessions/{sessionId}` |
| Liên hệ khẩn cấp | `GET` và `POST` trên `/api/v1/profiles/{id}/emergency-contacts`, `PUT` và `DELETE` trên liên hệ cụ thể. Chủ hồ sơ có quyền cập nhật |
| Thông báo chăm sóc | `GET /api/v1/notifications`, `PUT /api/v1/notifications/{id}/read` |
| Quản trị camera | `POST /api/v1/cameras`, `PUT` và `DELETE` tại `/api/v1/cameras/{id}`. `GET` và `POST` tại `/cameras/{id}/viewers` sau tiền tố `/api/v1` để xem danh sách và cấp quyền bằng email. `DELETE` tại `/cameras/{id}/viewers/{userId}` thu hồi quyền. |
| Nhận diện người thân | `GET /api/v1/family/face-templates`, `PUT` và `DELETE` tại `/api/v1/family/face-templates/{profileId}`. Yêu cầu so khớp dùng `POST /api/v1/cameras/{id}/stream-sessions/{sessionId}/recognize` cùng hai token của phiên video. |
| Sự cố gia đình | Danh sách, chi tiết, tiếp nhận, trạng thái và lịch sử tại `/api/v1/profiles/{id}/incidents`. |

Token tài khoản chỉ giữ trong bộ nhớ của trang. HLS gửi Bearer và `X-Stream-Token` cho playlist và segment qua proxy hiện có. Khi phiên HLS hết hạn trong lúc xem, web tự yêu cầu phiên mới và backend kiểm tra lại quyền. Trình duyệt cần hỗ trợ phát HLS qua MSE hoặc Managed Media Source.

Trạng thái nguồn camera phản ánh lần backend quan sát gần nhất. Trang **Cảnh báo AI** hiển thị nghi ngờ té ngã, nằm bất động, camera, biểu đồ tín hiệu, người được nhận diện trong phạm vi quyền và trạng thái tiếp nhận. Chủ camera có thể gắn hồ sơ cho cảnh báo chưa xác định. [Chạy worker và thử gọi mô phỏng](../docs/features/AI_MONITORING.md)

## Kiểm thử trước khi áp dụng thiết kế mới ngày 19/11/2026

`npm install`, `npm run build` và `npm run dev` đã chạy thành công. Kiểm thử Chrome trên cả dev server và bản build qua Vite Preview dùng API Spring Boot thật và H2 riêng. Các luồng đã kiểm tra gồm đăng nhập, thu hồi token khi đăng xuất, hồ sơ, quản lý liên hệ và camera theo quyền. Giao diện được kiểm tra ở desktop 1440×900 và kích thước điện thoại 390×844. Màn hình đăng nhập còn được kiểm tra ở chiều rộng 320 px.

Samsung A21 phát video thật 640×480 qua MediaMTX và HLS proxy trên bản build React. Chrome giải mã được video ở cả kích thước desktop và giả lập điện thoại. Playlist và segment đều mang hai header xác thực. Nút **Dừng xem** đóng phiên bằng HTTP 204 và playlist của phiên đã đóng trả HTTP 410. Kết quả nằm trong `target/frontend-browser-a21-live.log`.
