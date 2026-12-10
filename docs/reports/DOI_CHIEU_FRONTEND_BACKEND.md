# Đối chiếu thiết kế frontend với backend S-Healthy

Cập nhật 19/11/2026 theo thiết kế trong `project.zip`. Bản web trong `frontend/` dùng bố cục, bảng màu, điều hướng, thẻ tổng quan và favicon từ thiết kế. Giao diện chạy bằng React, TypeScript và Vite của dự án, kết nối API Spring Boot qua `/api/v1`.

## Những gì đã sử dụng được trên web

| Mục trên thiết kế | Tích hợp hiện tại |
| --- | --- |
| Tổng quan | Hiển thị số hồ sơ được phép xem. Số camera và liên hệ tính theo hồ sơ đang chọn. Danh sách hồ sơ và khối camera dùng dữ liệu thật. Thẻ cảnh báo AI hiển thị `—` khi chưa có nguồn cảnh báo. |
| Hồ sơ người thân | Xem danh sách và chi tiết, chuyển hồ sơ ở thanh bên, thêm, sửa và xóa hồ sơ theo quyền. Chủ hồ sơ quản lý địa chỉ giám sát và thành viên được chia sẻ. |
| Camera trực tiếp | Phát/dừng HLS, chọn thiết bị và xem trạng thái nguồn. Chủ hồ sơ có thể thêm, cập nhật cả cấu hình, xóa camera và cấp/thu hồi `CAMERA_VIEW`. |
| Liên hệ khẩn cấp | Xem danh sách theo hồ sơ đang chọn. Chủ hồ sơ thêm, sửa, xóa liên hệ và đặt thứ tự ưu tiên. |
| Thông báo | Nút chuông mở hộp thông báo thật của tài khoản, hỗ trợ phân trang và đánh dấu đã đọc. Chuông hiện dấu chấm khi API trả về thông báo chưa đọc. |
| Tài khoản | Đăng ký bằng họ tên, email và mật khẩu, đăng nhập, xem thông tin tài khoản và đăng xuất. |
| Tìm kiếm | Tìm theo tên hồ sơ và tên camera trong dữ liệu đã tải mà tài khoản có quyền xem. Hỗ trợ gõ tiếng Việt không dấu trên desktop và điện thoại. |
| Sự cố gia đình | Xem danh sách, chi tiết và lịch sử, tiếp nhận hoặc chuyển tiến độ theo quyền. Mở từ chi tiết hồ sơ hoặc mục **Cảnh báo AI**. |

[Báo cáo triển khai, API và kiểm thử](FRONTEND_COMPLETION_REPORT.md)

## Thiết kế có mục hiển thị nhưng backend chưa đáp ứng

| Mục | Chênh lệch | Hiển thị hiện tại |
| --- | --- | --- |
| Cảnh báo AI, số cảnh báo hôm nay, cảnh báo gần đây | Chưa có AI Worker, API sự kiện camera, thống kê cảnh báo AI hoặc luồng xác nhận cảnh báo AI. Backend có sự cố do người dùng ghi nhận và thông báo chăm sóc. | Giữ mục **Cảnh báo AI** ở trạng thái chờ tích hợp, có lối vào **Xem sự cố đã ghi nhận** và hộp thông báo chăm sóc. |
| Trạng thái giám sát camera liên tục | Backend cung cấp kết quả lần kiểm tra nguồn gần nhất và phiên xem HLS. Chưa có heartbeat AI hoặc cảnh báo tự động khi camera mất hình. | Trang camera hiển thị trạng thái kiểm tra và trạng thái phát riêng. Tổng quan hiển thị camera đã bật/tắt. |
| Bộ chuyển “Gia đình” và “Gói chăm sóc cơ bản” | Mô hình hiện tại chia sẻ theo từng hồ sơ. Chưa có thực thể nhóm gia đình, gói thuê bao hoặc thanh toán. | Bộ chọn ở thanh bên chuyển **hồ sơ đang xem**. |
| Tìm kiếm trên thanh đầu trang | Chưa có API tìm kiếm toàn hệ thống. | Tìm cục bộ theo tên hồ sơ và camera được phép xem. |
| Cài đặt tài khoản | API tài khoản có đăng ký, đăng nhập, xem thông tin và đăng xuất. Chưa có sửa hồ sơ tài khoản, đổi/quên mật khẩu hoặc quản lý tùy chọn tài khoản. | Mục **Tài khoản** hiển thị thông tin phiên và nút đăng xuất. Token phiên lưu trong bộ nhớ của trang, nên tải lại trang cần đăng nhập lại. |
| Trợ giúp, bảo mật và quyền riêng tư trong chân trang mẫu | Mẫu chỉ có chữ hiển thị. Dự án chưa có các trang nội dung tương ứng. | Chân trang hiển thị tên sản phẩm. Khối hỗ trợ ở thanh bên dẫn đến **Liên hệ khẩn cấp**. |
| Liên lạc tự động | Chưa có push thiết bị, gọi điện tự động, nhật ký gọi hay luân chuyển người nhận. API SOS và hộp thông báo trong ứng dụng đã có. | Danh sách liên hệ dùng để tra cứu và quản lý người hỗ trợ. |

## Backend đã có API nhưng frontend mới chưa có thao tác tương ứng

| Nhóm backend | Chức năng cần test qua Swagger hoặc Postman |
| --- | --- |
| Nhật ký | Tạo, sửa, xóa, xem lịch sử và tổng hợp theo ngày/múi giờ. |
| Hồ sơ sức khỏe và bệnh án | Quản lý bệnh nền, tiền sử, dị ứng, tải lên và tải xuống tài liệu. |
| Chỉ số sức khỏe | Nhập và quản lý huyết áp, nhịp tim, nhiệt độ. Xem lịch sử và dữ liệu biểu đồ. |
| SOS và sự cố | Gửi/tiếp nhận SOS, tạo/sửa/xóa sự cố và quản lý bằng chứng. Web xem được sự cố đã ghi nhận, chuyển tiến độ và đọc lịch sử. |
| Nhắc thuốc và tái khám | Lập lịch, xem lịch nhắc, xác nhận lần uống thuốc, quản lý lịch tái khám và lịch sử. |
| Ca và bàn giao | Quản lý ca chăm sóc và bàn giao khi bật `app.features.institutional-care-enabled=true`. |

Danh sách endpoint, dữ liệu gửi và quyền có trong [API inventory](../postman/api-inventory.json) và [hướng dẫn Swagger](../api/SWAGGER.md).

## Chạy trên máy phát triển

Giữ PostgreSQL hoạt động. Từ thư mục chứa `pom.xml`, chạy backend rồi giữ terminal mở:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-backend.ps1
```

Mở terminal thứ hai và chạy frontend. Dùng `npm.cmd ci` khi cần cài lại thư viện từ lockfile.

```powershell
cd frontend
npm.cmd run dev
```

Mở [web](http://127.0.0.1:5174) và [Swagger](http://localhost:8080/swagger-ui.html). Muốn xem video, khởi động MediaMTX và dùng camera RTSP đã cấu hình cho hồ sơ đang chọn. [Hướng dẫn streaming](../guides/CAMERA_STREAMING.md)

## Kiểm thử bản tích hợp

- `npm.cmd run build` đã kiểm tra TypeScript và tạo bản tĩnh thành công.
- Đã thử trên Chrome với Spring Boot và H2 riêng. Các luồng đạt gồm đăng nhập/đăng xuất, tạo/sửa hồ sơ, quản lý liên hệ, đọc thông báo SOS, chọn hồ sơ/camera qua tìm kiếm và giới hạn quyền của tài khoản được chia sẻ.
- Chrome đã giải mã video HLS từ nguồn RTSP giả lập qua MediaMTX. Playlist và đoạn video có hai header xác thực, nút **Dừng xem** đóng phiên bằng HTTP `204`.
- Đã kiểm tra bố cục desktop `1440×900`, menu di động ở `390px` và tìm kiếm ở `320px`. Kết quả Samsung A21 là kiểm thử phần cứng của bản web trước đó. [Báo cáo camera trên phiên bản trước](../../frontend/README.md#kiểm-thử-trước-khi-áp-dụng-thiết-kế-mới-ngày-19112026)
