# Báo cáo hoàn thiện frontend S-Healthy

Cập nhật 19/11/2026. Phạm vi gồm hồ sơ người thân, địa chỉ, chia sẻ, quản trị camera, quyền xem và xử lý sự cố.

## Chức năng và API đã kết nối

Các đường dẫn bên dưới có tiền tố `/api/v1`.

| Chức năng | API | Hành vi giao diện |
| --- | --- | --- |
| Xóa hồ sơ | `DELETE /profiles/{id}` | Chủ hồ sơ xác nhận tác động trước khi xóa. Web chờ đóng phiên camera trong tab, sau đó gửi yêu cầu. Khi thành công, danh sách được đồng bộ và tự chọn hồ sơ còn lại. |
| Địa chỉ giám sát | `GET /profiles/{id}/address`, `PUT /profiles/{id}/address`, `DELETE /profiles/{id}/address` | Chủ hồ sơ thêm, sửa và xóa. Thành viên được chia sẻ đọc. Hai tọa độ là tùy chọn và phải cùng có giá trị nếu nhập. |
| Chia sẻ hồ sơ | `GET /profiles/{id}/caregivers`, `POST /profiles/{id}/caregivers`, `DELETE /profiles/{id}/caregivers/{userId}` | Hiện họ tên, email và vai trò. Chủ hồ sơ thêm bằng email đã đăng ký và xác nhận trước khi thu hồi. |
| Quản trị camera | `GET /cameras/viewable`, `POST /cameras`, `PUT /cameras/{id}`, `DELETE /cameras/{id}` | Chủ hồ sơ tạo, sửa và xóa camera. Biểu mẫu sửa có tùy chọn bật/tắt. URL và thông tin đăng nhập nguồn nhập lại khi lưu cấu hình. Web đóng phiên đang xem trước khi thay cấu hình hoặc xóa. |
| Kiểm tra camera | `GET /cameras/{id}/status`, `POST /cameras/{id}/check-connection` | Hiện trạng thái nguồn kiểm tra gần nhất và thời điểm kiểm tra. Trạng thái phát HLS và trạng thái chờ tích hợp AI hiển thị riêng. |
| Quyền xem camera | `PUT /cameras/{id}/viewers/{userId}`, `DELETE /cameras/{id}/viewers/{userId}` | Chủ camera chọn người đã được chia sẻ hồ sơ. Cấp quyền gọi API, thu hồi cần xác nhận. Giao diện chỉ xác nhận kết quả thao tác vừa thực hiện. |
| Sự cố gia đình | `GET /profiles/{id}/incidents`, `GET /profiles/{id}/incidents/{incidentId}`, `POST .../{incidentId}/acknowledge`, `PUT .../{incidentId}/status`, `GET .../{incidentId}/history` | Mở từ chi tiết hồ sơ hoặc **Cảnh báo AI → Xem sự cố đã ghi nhận**. Có danh sách, chi tiết, tiếp nhận, chuyển từng bước, kết quả bắt buộc khi giải quyết và lịch sử phân trang. |

Người được chia sẻ có thể tiếp nhận sự cố còn mở. Sau đó chủ hồ sơ hoặc chính tài khoản đã tiếp nhận mới có thao tác chuyển tiến độ. Tên người thao tác lấy từ danh sách thành viên có thể đọc, trường hợp thiếu tên dùng ID tài khoản được API trả về. Nguồn `MANUAL` hiện là **Ghi nhận thủ công**, nguồn `SYSTEM` hiện là **Hệ thống**.

## Các phần phụ thuộc backend

| Hạng mục | Giới hạn hiện tại | Đề xuất tối thiểu |
| --- | --- | --- |
| Bật/tắt nhanh camera | `PUT /cameras/{id}` thay toàn bộ cấu hình và cần URL nguồn. Khi nguồn có xác thực, biểu mẫu yêu cầu nhập lại thông tin đăng nhập. | Thêm `PATCH /cameras/{id}/enabled` nhận `enabled`, kiểm tra quyền chủ sở hữu và xử lý phiên đang mở khi tắt. |
| Xem trạng thái `CAMERA_VIEW` đã lưu | API hiện có cấp và thu hồi theo `userId`. Danh sách thành viên chia sẻ chỉ xác định ai đủ điều kiện được cấp. | Thêm `GET /cameras/{id}/viewers` giới hạn quyền chủ camera, trả danh sách tài khoản đã được cấp. |
| Cảnh báo AI | Chưa có API xác nhận sự kiện từ AI Worker. Trang **Cảnh báo AI** hiển thị trạng thái chờ tích hợp và có lối vào trang sự cố. | Khi có nguồn sự kiện, bổ sung hợp đồng dữ liệu có thể xác định xuất xứ AI trước khi hiển thị nhãn và thống kê. |

## Tệp triển khai

| Loại | Tệp |
| --- | --- |
| Mới | `frontend/src/careTypes.ts`, `ManagementUi.tsx`, `ProfileAddress.tsx`, `Caregivers.tsx`, `CameraManagement.tsx`, `CameraViewers.tsx`, `Incidents.tsx` |
| Sửa | `frontend/src/api.ts`, `ui.ts`, `Dashboard.tsx`, `Profiles.tsx`, `CameraPanel.tsx`, `styles.css` |
| Tài liệu | `docs/reports/FRONTEND_COMPLETION_REPORT.md`, `docs/reports/DOI_CHIEU_FRONTEND_BACKEND.md`, `frontend/README.md` |

## Kiểm thử

- `npm.cmd run build` đã chạy thành công, bao gồm kiểm tra TypeScript và build Vite.
- Chrome chạy bản build với Spring Boot thật và H2 riêng. Các ca đã đạt gồm xác nhận xóa địa chỉ, thành viên chỉ đọc, cấp/thu hồi chia sẻ, giới hạn người chuyển tiến độ, lịch sử xử lý, phản hồi `400/401/403/404/409` và thử lại sau khi ngắt một yêu cầu mạng. Đã kiểm tra giao diện ở `1440px`, `390px` và `320px`.
- MediaMTX nhận video RTSP giả lập từ FFmpeg. Chrome giải mã video HLS, gửi cả hai header xác thực, đóng phiên khi bấm dừng, đổi camera hoặc đăng xuất. Thu hồi `CAMERA_VIEW` trả `403` trên yêu cầu HLS và làm trình phát dừng. Thu hồi chia sẻ chặn cả hồ sơ và HLS. Đã thử cấu hình bật/tắt, nguồn offline, camera bị xóa từ phiên khác và thứ tự đóng phiên trước khi xóa camera.
- Xóa hồ sơ có camera đã được thử trên H2. Yêu cầu đóng phiên trả `204` trước yêu cầu xóa hồ sơ. Camera liên quan mất khỏi API và giao diện chọn hồ sơ còn lại.
- Samsung Galaxy A21 có kết quả kiểm thử ở đợt trước. Đợt kiểm thử này dùng nguồn giả lập. [Báo cáo camera trên thiết bị thật](../features/CORE_MONITORING.md)
