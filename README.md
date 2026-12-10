> **Cập nhật Camera Streaming 19/11/2026.** Đã xác minh Samsung A21 phát qua HLS trên Chrome. Xem [hướng dẫn triển khai camera](docs/guides/CAMERA_STREAMING.md).

# S-Healthy — Theo dõi sức khỏe người thân lớn tuổi trong gia đình

Xem [đối chiếu thiết kế frontend mới với backend](docs/reports/DOI_CHIEU_FRONTEND_BACKEND.md) để biết tính năng đã nối API, tính năng còn thiếu và cách test. [Tổng quan kiến trúc và API](docs/reports/HIEN_TRANG_DU_AN.md)

Trọng tâm phát triển hiện tại là giám sát an toàn người cao tuổi tại nhà bằng Camera AI. [Kết quả kiểm thử Samsung A21 và kế hoạch triển khai](docs/features/CORE_MONITORING.md) mô tả phạm vi website, AI Worker và cảnh báo qua điện thoại.

Website React + TypeScript nằm trong `frontend/`. Xem [hướng dẫn chạy website](frontend/README.md).

Backend Java 21 / Spring Boot 4.1.2 / PostgreSQL cung cấp API cho gia đình. Website hỗ trợ hồ sơ, nhật ký, bệnh án, chỉ số, SOS, sự cố, nhắc thuốc, tái khám và thông báo chăm sóc. Bản giám sát thử nghiệm có cảnh báo nghi ngờ té ngã, nằm bất động và cuộc gọi mô phỏng. [Các luồng web và cấu hình chạy](docs/guides/CARE_WEB.md) · [Chạy worker và demo](docs/features/AI_MONITORING.md)

## Hiện trạng sau bốn module sức khỏe

| Nhóm | Đã triển khai |
|---|---|
| Tài khoản/hồ sơ | Đăng ký, đăng nhập, thu hồi phiên; hồ sơ, địa chỉ, liên hệ và chia sẻ người thân |
| Hồ sơ sức khỏe | Bệnh nền, tiền sử/điều trị, dị ứng; owner quản lý, thành viên được đọc |
| Tài liệu bệnh án | PDF/PNG/JPG/JPEG tối đa 10 MB, metadata trong PostgreSQL, kho file riêng và tải xuống có quyền |
| Chỉ số | Huyết áp, nhịp tim, nhiệt độ; lịch sử/lọc/phân trang và dữ liệu biểu đồ ngày/tuần/tháng |
| Nhật ký | CRUD cũ và tổng hợp theo ngày/múi giờ; không tự suy diễn ngày thiếu dữ liệu |
| Sự cố | Luồng trạng thái, người tiếp nhận, kết quả, lịch sử, bằng chứng có quyền và liên kết SOS |
| Nhắc thuốc | Ngày/tuần, nhiều giờ, múi giờ, lịch hôm nay, TAKEN/SKIPPED/NOT_TAKEN, giữ lịch sử khi ngừng |
| Tái khám | Lịch hẹn, nhắc trước, sửa/hủy/hoàn thành và lịch sử |
| Scheduler | Con trỏ lưu bền, khóa/UNIQUE chống trùng, xử lý lại lịch đến hạn sau gián đoạn |
| Thông báo | Hộp thông báo cho SOS, sự cố và lịch nhắc. Web Push có chế độ mô phỏng và cấu hình VAPID. |
| Camera | Cấu hình mã hóa, MediaMTX/HLS proxy có quyền, phiên xem và demo. Worker giám sát dùng phiên riêng và ghi cảnh báo vào hệ thống. |

Các báo cáo cũ ghi số bảng và API tại mốc V8. Hiện migration V9 bổ sung mẫu nhận diện và V10 bổ sung cảnh báo camera. [Kết quả kiểm thử giám sát](docs/features/AI_MONITORING.md#kết-quả-thử-nghiệm-ngày-28112026)

Chi tiết API/payload/quyền/cấu hình: [HEALTH_MODULES.md](docs/features/HEALTH_MODULES.md). Báo cáo từng giai đoạn và lệnh đã chạy: [IMPLEMENTATION_REPORT.md](docs/reports/IMPLEMENTATION_REPORT.md). Không mô tả các giới hạn nhập liệu kỹ thuật là ngưỡng chẩn đoán; không tự kê đơn/thay liều.

## Lưu trữ tài liệu và lịch nhắc

Kho mặc định `.shealthy-storage` được bỏ qua Git; dùng `app.medical.storage-directory`/`MEDICAL_STORAGE_DIRECTORY` để đặt kho riêng. Upload có bù khi DB rollback; xóa tài liệu/hồ sơ dùng hàng đợi dọn file có retry. Chỉ nhận các file do server quản lý, không có public URL. Chưa OCR/quét mã độc.

Scheduler mặc định chạy mỗi 30 giây; `app.reminders.scheduler-enabled=false` tắt trigger (test dùng Clock giả và gọi bộ xử lý trực tiếp). Một lịch xử lý tối đa 100 lần nhắc/lượt để tránh transaction không giới hạn; backlog tiếp tục ở lượt sau. Xác nhận đã đọc không phải xác nhận đã uống thuốc hay đã xử lý sự cố.

## Phần mở rộng

`app.features.institutional-care-enabled=false` giữ chế độ gia đình: không đăng ký API/Swagger ca/bàn giao, không chặn thu hồi quyền vì ca cũ, lọc ba loại thông báo ca/bàn giao trước phân trang. Đổi thành true và khởi động lại để dùng module mở rộng. Bảng/dữ liệu cũ được giữ; cần rà soát phân công cũ nếu đã thu hồi thành viên trong chế độ gia đình.

Hồ sơ trẻ em dùng các luồng chăm sóc chung. Nhận diện té ngã dành riêng cho trẻ em cần dữ liệu đánh giá. Ca chăm sóc và bàn giao dùng cờ cấu hình cho cơ sở chăm sóc. Streaming đã được thử với nguồn giả lập và Samsung A21 trên bản build React. Giám sát AI được kiểm tra riêng theo [báo cáo thử nghiệm](docs/features/AI_MONITORING.md).

## Chạy trên Windows

Yêu cầu: JDK 21, Maven hoặc Maven Wrapper, PostgreSQL. Docker là phương án tùy chọn để chạy database.

### Một lần bấm Run trong IntelliJ

Khi PostgreSQL đã chạy và `.env` đã được thiết lập, chọn **S-Healthy Local** trong danh sách cấu hình Run rồi bấm **▶**. Bạn cũng có thể bấm **Run** cạnh `main()` trong `SHealthyLocalApplication.java`.

Java đọc `.env`, chạy Spring Boot, chạy giao diện Vite và mở `http://127.0.0.1:5174` trong trình duyệt. Cần Node.js 22.12 trở lên trên `PATH`. Nếu thiếu thư viện frontend, lần Run đầu sẽ chạy `npm ci`. MediaMTX tự chạy khi có `target/camera-tools/mediamtx/mediamtx.exe` và `STREAMING_INTERNAL_PASSWORD` trong `.env`. Bấm **Stop** để dừng phiên chạy. Nếu trước đó đã chạy backend hoặc Vite bằng terminal, hãy dừng phiên cũ để giải phóng cổng `8080` và `5174`.

### Thiết lập lần đầu và chạy riêng backend

Tại Terminal của IntelliJ, trong thư mục chứa `pom.xml`:

```powershell
.\scripts\initialize-local-env.ps1
```

Script tạo `.env` với mật khẩu database và khóa mã hóa camera ngẫu nhiên; không ghi đè file đã có. File này đã được bỏ qua trong `.gitignore`. Giữ nguyên `CAMERA_ENCRYPTION_KEY` khi khởi động lại, vì dữ liệu camera cũ cần khóa đó để giải mã. Không dùng khóa cố định trong test cho dữ liệu thật.

Chọn **một** cách chuẩn bị database:

**A. Đã cài PostgreSQL / pgAdmin:** dùng tài khoản quản trị của PostgreSQL tạo role `shealthy` có quyền LOGIN và mật khẩu giống `DB_PASSWORD` trong `.env`; tạo database `shealthy_db` với owner là role này. Nếu đã có database khác, sửa `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` cho phù hợp. DDL minh họa, thay mật khẩu trước khi chạy:

```sql
CREATE ROLE shealthy LOGIN PASSWORD 'mat_khau_giong_DB_PASSWORD_trong_file_env';
CREATE DATABASE shealthy_db OWNER shealthy;
```

**B. Dùng Docker Desktop:** bật Docker Desktop rồi chạy:

```powershell
docker compose up -d db
```

Nếu cổng 5432 đang được PostgreSQL khác sử dụng, chọn cách A hoặc đổi cổng bên trái trong `compose.yaml` và sửa cổng trong `DB_URL`. Database Docker dùng volume lưu bền; đổi mật khẩu trong `.env` sau lần khởi tạo đầu không tự đổi mật khẩu của role đã có.

Khởi động Backend:

```powershell
.\scripts\start-backend.ps1
```

Script nạp `.env` vào môi trường của tiến trình rồi chạy Maven. Nếu muốn chạy riêng `AppTheoDoiSucKhoeApplication` trực tiếp trong IntelliJ, mở Run → Edit Configurations, thêm các biến cần thiết từ `.env` vào Environment variables và chọn JDK 21.

API chạy ở `http://localhost:8080/api/v1`. Flyway tự tạo bảng khi chạy lần đầu; Hibernate kiểm tra cấu trúc thay vì tự sửa bảng. Dùng database trống cho lần khởi tạo đầu; không bật `ddl-auto=create` vì sẽ mất dữ liệu.

## Gọi API và kiểm thử

- [Bộ JSON/Postman kiểm thử toàn bộ 108 API](docs/postman/README.md): collection, environment, body mẫu và danh sách endpoint.
- Swagger UI: http://localhost:8080/swagger-ui.html — đăng nhập để lấy `accessToken`, bấm **Authorize** và dán token (không thêm `Bearer `).
- [Hướng dẫn test từng bước bằng Swagger](docs/api/SWAGGER.md); OpenAPI JSON tại http://localhost:8080/v3/api-docs.
- [Tài liệu API, JSON mẫu và mã lỗi](docs/api/API.md)
- [Request chạy lần lượt trong IntelliJ HTTP Client](docs/api/http/shealthy.http); nếu IDE không hỗ trợ HTTP Client, dùng Postman theo tài liệu API.
- [Giải pháp camera và phạm vi đã triển khai](docs/features/CAMERA.md)
- [Phạm vi và yêu cầu bản gia đình đã xác nhận](docs/features/FAMILY_SCOPE.md)
- [Tổng hợp dự án và đối chiếu hiện trạng](docs/architecture/PROJECT_SUMMARY.md)
- [API nhật ký, chia sẻ người thân, SOS và phần mở rộng hiện có](docs/api/CARE_WORKFLOWS.md)
- [Request mẫu hai người thân, không cần phân ca/bàn giao](docs/api/http/family-workflows.http)
- [Request cũ, có bước phân ca/bàn giao tùy chọn cho bản mở rộng](docs/api/http/care-workflows.http)

```powershell
mvn test
```

Test mặc định dùng H2 và chạy migration thật. Bộ giai đoạn sức khỏe có 49 ca; đợt camera thêm 9 integration test và 2 native/synthetic test opt-in. Xem báo cáo lệnh, số test và giới hạn tại docs/IMPLEMENTATION_REPORT.md.

Có thể chạy cùng bộ kiểm thử trên **database PostgreSQL kiểm thử riêng, trống** bằng các biến sau. Bộ test xóa dữ liệu trong các bảng ứng dụng trước mỗi ca, không trỏ vào database sử dụng thực tế:

```powershell
$env:TEST_DB_URL='jdbc:postgresql://localhost:5432/shealthy_test'
$env:TEST_DB_DRIVER='org.postgresql.Driver'
$env:TEST_DB_USERNAME='tai_khoan_test'
$env:TEST_DB_PASSWORD='mat_khau_test'
mvn test
```

## Cấu trúc và quyền

- `auth`: đăng ký, BCrypt, Bearer token ngẫu nhiên 256 bit, phiên đăng nhập và đăng xuất. Database chỉ lưu SHA-256 của token; phiên hết hạn sau 12 giờ, được dọn định kỳ. Đây là opaque token, không phải JWT, không cần client giải mã token.
- `profile`: CRUD hồ sơ, một địa chỉ giám sát/hồ sơ, nhiều liên hệ khẩn cấp. Priority nhỏ hơn được xếp trước.
- `camera`: CRUD camera, kiểm tra URL RTSP/RTSPS, mã hóa AES-256-GCM cho nguồn hình và thông tin đăng nhập camera.
- `sharing`: nhóm chăm sóc và kiểm tra quyền truy cập hồ sơ.
- `diary`: nhật ký chăm sóc, lịch sử và lọc theo thời gian/nhóm.
- `sos`, `notification`: yêu cầu hỗ trợ, xác nhận tiếp nhận và hộp thông báo trong ứng dụng.
- `shift`: lịch phân công và bàn giao đã có trong mã, dành cho hướng mở rộng cơ sở chăm sóc sau bản gia đình.
- `config`, `common`: Spring Security, CORS, validation, lỗi dạng Problem Details.
- `db/migration`: cấu trúc dữ liệu được quản lý bằng Flyway.

Trong API hiện tại, chủ hồ sơ quản lý thông tin, địa chỉ, liên hệ, cấu hình camera và chia sẻ cho người thân. Người được chia sẻ được xem hồ sơ/địa chỉ/liên hệ, cùng ghi nhật ký và tạo/tiếp nhận SOS. Cấu hình camera chỉ chủ tài khoản quản lý; thành viên phải được cấp CAMERA_VIEW riêng để xem video. Owner và người thao tác lấy từ token phía server. Quyền lịch ca/bàn giao chỉ được cung cấp qua API khi bật phần mở rộng. Chưa có quyền quản trị hệ thống, quên mật khẩu hoặc xác minh email.

Xóa hồ sơ hiện sẽ xóa toàn bộ dữ liệu chăm sóc trực thuộc. Chưa có video/bằng chứng nên thao tác này chưa liên quan chính sách xóa tệp video.

Phần camera đã bổ sung kiểm tra nguồn và HLS có xác thực; chưa phát hiện AI. SOS do người dùng chủ động tạo và có thông báo trong ứng dụng. Camera bật sẽ ở `NOT_CONNECTED`, camera tắt ở `DISABLED`; việc lưu thành công chưa xác nhận kết nối thiết bị.
