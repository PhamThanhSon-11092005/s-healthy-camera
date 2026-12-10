# Luồng chăm sóc trên web và giám sát trực tiếp

## Chạy thử trên Windows

Dùng cơ sở dữ liệu thử nghiệm riêng cho các bước có thay đổi dữ liệu. Backend đọc thông tin PostgreSQL và camera từ cấu hình chạy sẵn có. Flyway bổ sung V11 cho khóa gửi SOS, V12 cho đăng ký và hàng đợi Web Push, V13 cho nhà cung cấp cuộc gọi. Migration V1–V10 được giữ nguyên.

```powershell
# Terminal backend ở thư mục gốc
.\scripts\start-backend.ps1

# Terminal frontend ở thư mục gốc
Set-Location frontend
npm.cmd run build
npm.cmd run preview
```

Mở `http://127.0.0.1:5174`, đăng ký tài khoản thử, tạo hồ sơ `CHILD` hoặc `ELDERLY`, rồi mở chi tiết hồ sơ. Các luồng dùng phân quyền của hồ sơ. Trẻ em dùng cùng nghiệp vụ với các nhóm tuổi khác. Bộ phát hiện AI dành riêng cho trẻ em cần bộ quy tắc và dữ liệu đánh giá phù hợp.

| Luồng | Thao tác thử |
| --- | --- |
| Nhật ký | Chọn ngày, thêm bản ghi, sửa nội dung rồi xóa. Tổng hợp ngày hiển thị theo nhóm. |
| Hồ sơ sức khỏe | Chọn bệnh nền, tiền sử hoặc dị ứng. Chủ hồ sơ quản lý dữ liệu. Tệp PDF, PNG và JPG/JPEG tối đa 10 MB, tải bằng phiên đăng nhập. |
| Chỉ số | Nhập huyết áp, nhịp tim hoặc nhiệt độ. Lọc khoảng ngày và xem lịch sử, biểu đồ trung bình ngày. Ngày không đo giữ khoảng trống. |
| SOS | Mở đúng hồ sơ và gửi yêu cầu. Tài khoản được chia sẻ mở thông báo, xem yêu cầu và tiếp nhận. Gửi lại cùng mã gửi và nội dung giữ nguyên yêu cầu ban đầu. |
| Sự cố | Tạo sự cố thủ công, gắn tài liệu đã tải lên cùng hồ sơ, tiếp nhận và chuyển tiến độ. Việc gỡ bằng chứng giữ nguyên tệp bệnh án. |
| Thuốc | Tạo lịch theo giờ và múi giờ, thử một lần nhắc đến hạn rồi xác nhận. Hộp thông báo mở thẳng lần nhắc qua ID. |
| Tái khám | Tạo lịch hẹn tương lai, xem nhắc trước, hoàn thành sau giờ hẹn hoặc hủy. Hộp thông báo mở đúng lịch. |
| Tổng quan | Xem tối đa ba cảnh báo gần đây theo quyền camera. Bấm **Xem tất cả** để mở trang cảnh báo. |
| Ca và bàn giao | Đặt `APP_FEATURES_INSTITUTIONAL_CARE_ENABLED=true` trong terminal backend rồi khởi động lại. Tạo hai ca liên tiếp, người ca trước gửi bàn giao và người ca sau xác nhận. Chế độ gia đình mặc định ẩn mục này. |

Các liên kết dạng `/#/care/<profile-id>/<mục>/<id-tài-nguyên>` giữ đích khi tải lại. Sau khi đăng nhập, giao diện lấy dữ liệu theo hồ sơ từ liên kết. Backend tiếp tục kiểm tra quyền cho mọi yêu cầu.

## Điểm cơ thể và trạng thái worker

Chạy MediaMTX và worker theo [hướng dẫn giám sát](../features/AI_MONITORING.md). Dùng video UR Fall qua nguồn RTSP mô phỏng cho demo. Mở **Camera trực tiếp** để kiểm tra nguồn và các điểm cơ thể. Giám sát nền hoạt động theo trạng thái bật của camera, kể cả sau khi đóng trang xem. Xem trạng thái worker qua `GET /api/v1/cameras/{cameraId}/monitoring/status`. Khi worker không cập nhật trong 12 giây, backend báo trạng thái đã cũ.

Trình duyệt dùng Pose Landmarker Lite để xác định các điểm cơ thể trên khung hình đang phát qua WebRTC hoặc HLS. Nếu trình duyệt không chạy được mô hình và cả trình phát lẫn worker đang dùng HLS, lớp điểm có thể dùng mẫu đồng bộ từ backend. Thu phóng dùng vùng ảnh thực. Nút toàn màn hình mở khung video có lớp điểm. Phiên xem hợp lệ là điều kiện để lấy mô hình hoặc dữ liệu điểm từ backend. Điểm cơ thể được giữ tạm trong RAM.

## Web Push

- `SHEALTHY_PUSH_MODE=off` là mặc định. Dùng `mock` để thử hàng đợi và cài đặt tài khoản với dữ liệu giả.
- Chế độ `webpush` cần origin HTTPS, hoặc localhost cho trình duyệt có hỗ trợ, một cặp khóa P-256 và trình duyệt cấp quyền nhận thông báo. Đặt `SHEALTHY_PUSH_PUBLIC_KEY` là điểm công khai chưa nén dạng base64url, `SHEALTHY_PUSH_PRIVATE_KEY` là khóa riêng PKCS#8 dạng base64url, và `SHEALTHY_PUSH_SUBJECT` là liên hệ dạng `mailto:` hoặc HTTPS.
- Vào **Tài khoản → Thông báo trên thiết bị** để bật hay tắt. Thông báo ngoài web hiển thị một câu chung rồi mở hộp thông báo. Ứng dụng yêu cầu đăng nhập và kiểm tra quyền khi mở nội dung.
- Đăng ký gắn với phiên đăng nhập. Đăng xuất hủy đăng ký trên trình duyệt và xóa dữ liệu qua phiên backend. Phản hồi 404/410 từ dịch vụ push xóa đăng ký. Hàng đợi phân biệt từng thông báo và đăng ký, với tối đa ba lượt gửi cho lỗi tạm thời.
- Mỗi thông báo được gửi dưới dạng tín hiệu Web Push không chứa dữ liệu hồ sơ. Dịch vụ thử `mock` chỉ ghi nhận kết quả trong cơ sở dữ liệu. [RFC 8030](https://www.rfc-editor.org/rfc/rfc8030) · [RFC 8292](https://www.rfc-editor.org/rfc/rfc8292)

## Mô phỏng cuộc gọi và cấu hình Twilio

Mặc định `MONITOR_VOICE_MODE=mock`. Đặt khóa riêng `MONITOR_MOCK_CALLBACK_KEY` để chạy cuộc gọi mô phỏng. Nếu thiếu khóa thì bộ mô phỏng không tạo cuộc gọi. Dùng `MONITOR_VOICE_MODE=off` để tắt. Lệnh thử phím bấm vẫn là `scripts/confirm-mock-call.ps1`.

Chế độ Twilio yêu cầu cấu hình đầy đủ. Các giá trị bên dưới là ví dụ để mô tả định dạng.

| Biến | Giá trị minh họa |
| --- | --- |
| `MONITOR_VOICE_MODE` | `twilio` |
| `TWILIO_ACCOUNT_SID` | `AC00000000000000000000000000000000` |
| `TWILIO_API_KEY_SID` | `SK00000000000000000000000000000000` |
| `TWILIO_API_KEY_SECRET` | `example-only` |
| `TWILIO_AUTH_TOKEN` | `example-auth-token-only` |
| `TWILIO_CALLER_ID` | `+12025550100` |
| `TWILIO_CALLBACK_ORIGIN` | `https://voice.example.test` |
| `TWILIO_EVENT_TYPES` | `FALL` mặc định. Có thể cấu hình `FALL,IMMOBILITY` theo nghiệp vụ. |

Cấu hình môi trường trong terminal trước khi chạy backend. Cổng tiếp nhận callback phải tới được từ nhà cung cấp qua HTTPS. Backend xác thực callback theo URL công khai đã cấu hình và tên tham số form. Kết quả phím số và tiến độ sự cố lưu riêng. Khi HTTP lỗi mà kết quả tạo cuộc gọi chưa rõ, hệ thống giữ trạng thái chưa xác định và không gửi lại cùng lần gọi. Trạng thái không trả lời được xác nhận có thể chuyển đến liên hệ dự phòng. [API cuộc gọi](https://www.twilio.com/docs/voice/api/call-resource) · [Xác thực callback](https://www.twilio.com/docs/usage/security)

## Lệnh kiểm thử

```powershell
.\mvnw.cmd -o '-Dcamera.native-test=true' '-Dcamera.synthetic-test=true' test
.\mvnw.cmd -o '-Dtest=CareCompletionIntegrationTest,TwilioCallbackIntegrationTest,MonitorIntegrationTest,MonitorMigrationTest' test
python worker/test_monitor.py -v
Set-Location frontend
npm.cmd run build
```

Để thử PostgreSQL, đặt `TEST_DB_URL`, `TEST_DB_DRIVER=org.postgresql.Driver`, `TEST_DB_USERNAME` và `TEST_DB_PASSWORD` trỏ vào cơ sở dữ liệu thử riêng. Dùng thêm một cơ sở dữ liệu thử trống qua `MONITOR_MIGRATION_TEST_URL`, `MONITOR_MIGRATION_TEST_USER` và `MONITOR_MIGRATION_TEST_PASSWORD` cho ca nâng cấp từ V9 lên V13.

## Kết quả kiểm thử ngày 28/11/2026

| Hạng mục | Kết quả |
| --- | --- |
| Backend H2 | 72 ca đạt, gồm hai ca MediaMTX native và ca nhắc thuốc qua nửa đêm theo giờ Việt Nam. [Nhật ký Maven](../../target/care-completion/backend-verified.log) |
| PostgreSQL 18.7 | 8 ca tích hợp đạt, gồm nâng dữ liệu mẫu từ V9 lên V13. [Nhật ký PostgreSQL](../../target/care-completion/postgres-release.log) |
| Web React | Build TypeScript và Vite thành công. Chrome chạy 13 điểm kiểm tra qua giao diện, gồm chuyển hồ sơ, quyền đã thu hồi, xem tài liệu, xác nhận thuốc sau khi tải lại, SOS và bàn giao. [Build web](../../target/care-completion/frontend-release.log) · [Kiểm thử Chrome](../../target/care-completion/browser-final.log) |
| Worker | 10 ca tự động đạt, gồm mốc chương trình HLS, gián đoạn và dữ liệu bị mất. [Nhật ký Python](../../target/care-completion/worker.log) |
| Push và cuộc gọi | Đăng ký và hàng đợi Web Push được kiểm tra ở chế độ mock. Cuộc gọi và xác nhận phím `1` đã chạy ở chế độ mock. Callback Twilio được kiểm thử bằng yêu cầu có chữ ký của bộ test. |

Nguồn trực tiếp trong phòng thử là clip UR Fall `fall-02` phát qua RTSP mô phỏng và MediaMTX. Chrome hiển thị đúng vùng ảnh 4:3 trong khung 16:9 và mở được toàn màn hình. Độ lệch lớn nhất giữa mốc được hỏi và mốc điểm do backend trả về là 222 ms trên 26 mẫu. Khi worker mất kết nối, web ẩn lớp điểm. Khi đổi camera, web bỏ dữ liệu camera trước. Worker gửi cảnh báo FALL trong khi phiên xem web đã đóng. [Nhật ký RTSP](../../target/care-completion/native-layout-verified.log) · [Ảnh lớp điểm](../../target/care-completion/native-4ed134bd81/overlay-fit.png)

[Video offline có biểu đồ và hình người que](../../target/fall-lab/fall-01-preview-h264.mp4) · [Màn hình cảnh báo và xác nhận cuộc gọi mô phỏng](../../target/fall-lab/alert-screen.png)

Các mục còn cần môi trường thật gồm camera vật lý, theo dõi dài hạn, phát Web Push từ dịch vụ trình duyệt và cuộc gọi Twilio ra mạng điện thoại. Muốn thử gọi cần cấu hình nhà cung cấp, quyền gọi vùng đích và số thử nghiệm đã đồng ý.

