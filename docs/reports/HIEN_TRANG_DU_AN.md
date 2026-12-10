# Hiện trạng backend và frontend S-Healthy

Cập nhật ngày **19/11/2026**. Phiên bản backend `0.0.1-SNAPSHOT`, frontend `0.1.0`.

Phạm vi giao diện trong tài liệu này ghi lại bản trước khi tích hợp `project.zip`. Xem [đối chiếu thiết kế mới với backend](DOI_CHIEU_FRONTEND_BACKEND.md) để test giao diện hiện tại.

## 1. Phạm vi dự án

S-Healthy hỗ trợ gia đình theo dõi và chăm sóc người thân lớn tuổi tại nhà. Backend quản lý hồ sơ, dữ liệu chăm sóc và quyền truy cập. Website hiện tập trung vào xem hồ sơ, quản lý liên hệ khẩn cấp và xem camera trực tiếp. Mô hình hồ sơ có nhóm tuổi `ELDERLY`, `CHILD` và `ADULT`, với quy trình hiện tại ưu tiên gia đình chăm sóc người cao tuổi.

| Hạng mục | Hiện trạng |
| --- | --- |
| Backend | 16 controller, 108 thao tác HTTP trong mã nguồn. Chế độ gia đình mặc định cung cấp 100 thao tác, 8 thao tác ca/bàn giao cần bật cấu hình mở rộng. |
| Cơ sở dữ liệu | PostgreSQL, 28 bảng nghiệp vụ và 8 migration Flyway. Số bảng nghiệp vụ không tính `flyway_schema_history`. |
| Frontend | React, TypeScript và Vite. Có đăng nhập và 5 mục sau đăng nhập. Mục **Cảnh báo** hiển thị trạng thái chờ dữ liệu. |
| Camera | Xem trực tiếp bằng HLS qua MediaMTX và Spring Boot. Samsung A21 đã phát video thật trên Chrome ở giao diện desktop và chế độ giả lập điện thoại. |
| AI và liên lạc | Phát hiện sự cố từ video, cảnh báo AI, push thiết bị và cuộc gọi tự động đang ở giai đoạn kế hoạch. Backend đã có thông báo lưu trong cơ sở dữ liệu và quy trình xử lý sự cố do người dùng ghi nhận. |

## 2. Kiến trúc và mã nguồn

- **Backend** dùng Java 21, Spring Boot 4.1.2, Spring MVC, Spring Security, Bean Validation, Spring Data JPA/Hibernate, Flyway và springdoc 3.2.0. Maven Wrapper dùng Maven 3.10.0. Entry point là `AppTheoDoiSucKhoeApplication` trong package `com.app_theo_doi_suc_khoe`. [pom.xml](../../pom.xml)
- **Frontend** yêu cầu Node.js từ 22.12. Phiên bản khóa trong `package-lock.json` gồm React và React DOM 19.3.1, TypeScript 5.9.3, Vite 8.3.8 và hls.js 1.6.19. Player của web tải hls.js khi cần phát. [package.json](../../frontend/package.json) · [package-lock.json](../../frontend/package-lock.json)
- **Luồng API** đi từ trình duyệt qua `/api/v1` đến Spring Security, controller và DTO, service kiểm tra quyền và xử lý nghiệp vụ, rồi repository truy cập PostgreSQL. Vite chuyển tiếp `/api` đến `http://127.0.0.1:8080` khi phát triển hoặc chạy preview. Có thể đổi backend đích bằng `SHEALTHY_BACKEND_URL` trong terminal chạy Vite. [vite.config.ts](../../frontend/vite.config.ts)
- **Luồng video** đi từ camera RTSP/RTSPS đến MediaMTX 1.15.4, qua proxy HLS có xác thực của Spring Boot, rồi đến player hls.js trong trình duyệt. MediaMTX đóng gói lại video hiện có, nên nguồn H.264 phù hợp cho luồng thử hiện tại. [Hướng dẫn streaming](../guides/CAMERA_STREAMING.md)

| Thư mục hoặc tệp | Nội dung |
| --- | --- |
| `src/main/java/` | Backend, chia package theo nghiệp vụ. Migration V6 cũng nằm tại đây. |
| `src/main/resources/` | `application.properties`, SQL Flyway, DDL sự cố, tài nguyên trang demo HLS. |
| `src/test/` | Kiểm thử tích hợp, OpenAPI, camera và cấu hình cơ sở dữ liệu test. |
| `frontend/src/` | `main.tsx` quản lý đăng nhập và phiên, `Dashboard.tsx` dựng màn hình, `api.ts` gọi API, `CameraPanel.tsx` phát video, `Contacts.tsx` quản lý liên hệ, `ui.ts` và `styles.css` hỗ trợ giao diện. |
| `scripts/`, `deploy/`, `compose*.yaml` | Khởi động backend, PostgreSQL qua Compose, MediaMTX bằng Docker hoặc Windows native, demo HLS riêng. |
| `docs/`, `docs/postman/` | Hướng dẫn, báo cáo kiểm thử, API inventory, Postman collection và environment mẫu. |
| `target/`, `frontend/dist/` | Kết quả build và kiểm thử ở máy phát triển. |

## 3. Backend và API

Các đường dẫn dưới đây dùng tiền tố `/api/v1`. Cột thao tác đếm theo cặp method và path.

| Nhóm | Đường dẫn | Số thao tác | Chức năng |
| --- | --- | ---: | --- |
| Tài khoản | `/auth` | 4 | Đăng ký, đăng nhập, thông tin tài khoản hiện tại và đăng xuất. |
| Hồ sơ, địa chỉ, liên hệ | `/profiles`, `/profiles/{id}/address`, `/profiles/{id}/emergency-contacts` | 13 | Quản lý hồ sơ người thân, địa chỉ giám sát và liên hệ theo thứ tự ưu tiên. |
| Chia sẻ hồ sơ | `/profiles/{id}/caregivers` | 3 | Danh sách thành viên, chia sẻ theo email tài khoản đã đăng ký, thu hồi quyền. |
| Nhật ký | `/profiles/{id}/diary-entries` | 6 | CRUD nhật ký và tổng hợp ngày theo múi giờ cho ăn uống, giấc ngủ, hoạt động, tình trạng và mục khác. Ngày trống có trạng thái riêng. |
| SOS | `/profiles/{id}/sos-requests` | 4 | Gửi SOS thủ công, xem yêu cầu, tiếp nhận và ghi người/thời điểm tiếp nhận. |
| Thông báo | `/notifications` | 2 | Danh sách thông báo của tài khoản và đánh dấu đã đọc. Dữ liệu phát sinh từ SOS, sự cố và lịch nhắc. |
| Cấu hình camera | `/cameras` | 5 | CRUD nguồn RTSP/RTSPS và bật/tắt camera. Chủ hồ sơ quản lý cấu hình. |
| Camera live và demo | `/cameras/viewable`, `/cameras/{id}/…`, `/camera-demo` | 10 | Danh sách được phép xem, `status`, `check-connection`, cấp/thu hồi quyền qua `viewers`, tạo/đóng phiên và phục vụ HLS qua `stream-sessions`. Hai thao tác phục vụ tài nguyên demo có xác thực. |
| Hồ sơ sức khỏe | `/profiles/{id}/medical` | 15 | Quản lý bệnh nền, tiền sử và điều trị đã ghi nhận, dị ứng. |
| Tài liệu bệnh án | `/profiles/{id}/medical/documents` | 5 | Tải lên, xem metadata, liệt kê, tải xuống và xóa. Hỗ trợ PDF, PNG, JPG/JPEG, tối đa 10 MB/tệp. |
| Chỉ số sức khỏe | `/profiles/{id}/health-measurements` | 6 | CRUD và lọc huyết áp, nhịp tim, nhiệt độ. API tổng hợp số liệu biểu đồ theo ngày, tuần hoặc tháng. |
| Sự cố gia đình | `/profiles/{id}/incidents` | 11 | Tạo và tiếp nhận sự cố, cập nhật tiến độ, xem lịch sử, gắn bằng chứng cùng hồ sơ và liên kết SOS khi có. |
| Nhắc thuốc | `/profiles/{id}/medication-reminders`, `/profiles/{id}/medication-intakes` | 8 | Lịch ngày/tuần theo múi giờ, tối đa 12 giờ/lịch, xem lịch hôm nay và ghi nhận từng lần dùng thuốc. |
| Tái khám | `/profiles/{id}/appointments` | 8 | Tạo, sửa, hủy, hoàn thành lịch hẹn, nhắc trước và xem lịch sử. |
| Ca và bàn giao | `/profiles/{id}/shifts` | 8 | Ca chăm sóc và bàn giao. Bật `app.features.institutional-care-enabled=true` để đăng ký nhóm API này. |

Danh mục đầy đủ từng method, path, kiểu dữ liệu gửi và HTTP thành công nằm trong [API inventory](../postman/api-inventory.json). Ví dụ request nằm trong [Postman](../postman/README.md), [API nền tảng](../api/API.md), [quy trình chăm sóc](../api/CARE_WORKFLOWS.md) và [module sức khỏe](../features/HEALTH_MODULES.md).

### Xác thực, phân quyền và trạng thái

- Backend băm mật khẩu bằng BCrypt. Đăng nhập cấp opaque Bearer token và database lưu bản băm SHA-256 của token. Phiên mặc định 12 giờ, đăng xuất thu hồi phiên. Người dùng có thể gọi đăng ký và đăng nhập hoặc mở Swagger/OpenAPI trước khi có token.
- Chủ hồ sơ quản lý hồ sơ, địa chỉ, liên hệ, chia sẻ, cấu hình camera, dữ liệu bệnh án và lịch. Thành viên được chia sẻ đọc các mục được cấp quyền, thêm nhật ký/chỉ số, tạo hoặc tiếp nhận sự cố và xác nhận lần nhắc. Thành viên còn quyền có thể sửa/xóa chỉ số mình tạo. Nhật ký dùng quy tắc riêng, thành viên có thể chỉnh bản ghi của nhau.
- Camera cần quyền `CAMERA_VIEW` cấp riêng cho thành viên đã được chia sẻ hồ sơ. Thu hồi quyền xem camera hoặc quyền hồ sơ kết thúc phiên xem liên quan. Username, password và URL RTSP của camera được mã hóa AES-256-GCM.
- Sự cố đi theo `OPEN → ACKNOWLEDGED → IN_PROGRESS → RESOLVED → CLOSED`. Bước `RESOLVED` yêu cầu kết quả. Đánh dấu đã đọc thông báo, tiếp nhận SOS và xử lý sự cố là các thao tác riêng.
- Scheduler lịch nhắc chạy mặc định mỗi 30 giây. PostgreSQL lưu mốc xử lý tiếp theo để chạy bù sau gián đoạn, có khóa và ràng buộc chống sinh trùng. Mỗi lần nhắc thuốc có thể được xác nhận `TAKEN`, `SKIPPED` hoặc `NOT_TAKEN`. Hủy lịch hẹn hoặc ngừng lịch thuốc vẫn giữ lịch sử.
- API dùng UUID, ngày `YYYY-MM-DD` và timestamp ISO-8601. Các API lịch sử phân trang bắt đầu từ `page=0`, kích thước `1–100`, mặc định `20`. Lỗi dùng Problem Details. Thường gặp `400` dữ liệu sai, `401` phiên thiếu/sai/hết hạn, `403` thao tác bị từ chối, `404` dữ liệu ngoài quyền hoặc tài nguyên không tồn tại, `409` trùng hoặc xung đột trạng thái. [Swagger](../api/SWAGGER.md)

## 4. Cơ sở dữ liệu và lưu tệp

| Migration | Bảng và thay đổi chính |
| --- | --- |
| V1 | `users`, `auth_sessions`, `care_profiles`, `monitoring_addresses`, `emergency_contacts`, `cameras` |
| V2 | `care_diary_entries` |
| V3 | `profile_caregivers`, `sos_requests`, `care_shifts`, `care_handovers`, `care_notifications` |
| V4 | `chronic_conditions`, `medical_histories`, `medical_allergies`, `medical_documents`, `file_deletion_tasks` |
| V5 | `health_measurements` |
| V6 | `care_incidents`, `incident_events`, `incident_evidence`, mở rộng nhóm thông báo. Java migration đọc SQL từ `db/ddl/incidents.sql`. |
| V7 | `medication_reminders`, `medication_reminder_times`, `medication_intake_logs`, `medical_appointments`, `appointment_events` |
| V8 | `camera_view_grants`, `camera_stream_sessions`, thêm trạng thái kết nối và thông tin lần kiểm tra vào `cameras`. |

Flyway cập nhật schema khi khởi động và Hibernate dùng `ddl-auto=validate`. Metadata bệnh án ở database, nội dung tệp ở kho riêng `.shealthy-storage` theo mặc định. Tải xuống qua API xác thực. Xóa tài liệu hoặc hồ sơ đưa tệp vào hàng đợi dọn có thử lại. Sao lưu dữ liệu cần cả PostgreSQL, kho tệp và khóa mã hóa camera. [Cấu hình backend](../../src/main/resources/application.properties) · [Chi tiết kho bệnh án](../features/HEALTH_MODULES.md#1-hồ-sơ-sức-khỏe-và-bệnh-án)

## 5. Frontend và phạm vi test trên web

| Màn hình | Bạn có thể test | API sử dụng |
| --- | --- | --- |
| Đăng nhập | Nhập email/mật khẩu, phản hồi sai thông tin, xử lý hết phiên và đăng xuất | `POST /auth/login`, `POST /auth/logout` |
| Tổng quan | Số hồ sơ, camera được xem của hồ sơ đang chọn và mở nhanh camera | `GET /profiles`, `GET /cameras/viewable` |
| Hồ sơ người thân | Danh sách, chi tiết và nhãn **Chủ hồ sơ** hoặc **Được chia sẻ** | `GET /profiles`, `GET /profiles/{id}` |
| Camera trực tiếp | Chọn camera, xem trạng thái, kiểm tra kết nối bằng tài khoản chủ, phát và dừng video | `GET /cameras/viewable`, `GET /cameras/{id}/status`, `POST /cameras/{id}/check-connection`, tạo/xóa phiên và tải HLS |
| Liên hệ khẩn cấp | Xem họ tên, quan hệ, số điện thoại và ưu tiên. Chủ hồ sơ được thêm, sửa và xóa. | GET/POST tại `/profiles/{id}/emergency-contacts`, PUT/DELETE tại liên hệ cụ thể |
| Cảnh báo | Giao diện trạng thái chờ dữ liệu cảnh báo AI | Màn hình hiện chưa gọi API. |

Đăng ký tài khoản, tạo/sửa hồ sơ, khai báo camera, cấp quyền, nhật ký, hồ sơ sức khỏe/bệnh án, chỉ số, SOS, sự cố, thông báo, nhắc thuốc và tái khám có API. Dùng Swagger hoặc Postman để test các luồng này. [Hướng dẫn frontend](../../frontend/README.md) · [Hướng dẫn Swagger](../api/SWAGGER.md)

Token đăng nhập và token video giữ trong bộ nhớ của trang. Tải lại trang cần đăng nhập lại. Player gửi cả `Authorization: Bearer …` và `X-Stream-Token` khi tải playlist và đoạn video. Phiên HLS mặc định 5 phút, tối đa 4 phiên/camera. Khi hết hạn, có thể mở phiên mới bằng **Xem trực tiếp**. Nút **Dừng xem**, đổi camera, rời màn hình camera hoặc đăng xuất sẽ yêu cầu đóng phiên. Trạng thái camera phản ánh lần backend quan sát gần nhất, còn giám sát liên tục là một phần của kế hoạch. [Cấu hình streaming](../guides/CAMERA_STREAMING.md)

## 6. Chạy trên Windows và test thủ công

### PostgreSQL và backend

Trong terminal PowerShell ở thư mục chứa `pom.xml`, với máy lần đầu cấu hình dự án, tạo `.env` bằng lệnh dưới đây. Script giữ nguyên tệp đã có.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\initialize-local-env.ps1
```

Dùng PostgreSQL có sẵn nếu database và role khớp `.env`. Với cách chạy bằng Docker, mở Docker Desktop rồi chạy `docker compose up -d db`. Hai cách mặc định dùng cổng `5432`, vì vậy chọn một cách cho cùng cổng.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-backend.ps1
```

Giữ terminal mở và chờ Spring Boot khởi động. API mặc định ở `http://localhost:8080/api/v1`. Mở [Swagger UI](http://localhost:8080/swagger-ui.html) hoặc [OpenAPI JSON](http://localhost:8080/v3/api-docs). Script backend nạp `.env`. Nếu chạy trực tiếp từ IntelliJ, nhập các biến tương ứng vào Run Configuration.

### Frontend

Mở terminal khác từ thư mục chứa `pom.xml`. Chạy `npm.cmd ci` khi cài thư viện lần đầu hoặc khi lockfile thay đổi.

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

Mở [website](http://127.0.0.1:5174). Vite dùng cổng cố định `5174`. `npm.cmd run build` kiểm tra TypeScript và tạo bản tĩnh trong `frontend/dist/`. Có thể dùng `npm.cmd run preview` để kiểm tra bản build sau khi dừng dev server đang dùng cổng đó. Khi triển khai bản tĩnh, cấu hình reverse proxy phục vụ `/api/` qua backend cùng origin.

### Camera và quy trình thử nhanh

- Thử giao diện cơ bản bằng cách đăng ký qua Swagger nếu cần, gọi login, dán `accessToken` vào **Authorize**, rồi tạo hồ sơ bằng `POST /api/v1/profiles`. Đăng nhập trên web, mở **Hồ sơ người thân** và thử thêm/sửa/xóa tại **Liên hệ khẩn cấp**.
- Để thử video, chạy MediaMTX từ một terminal riêng bằng `powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-mediamtx-native.ps1`, hoặc dùng dịch vụ `mediamtx` trong `compose.camera.yaml`. Khai báo IP và cổng nguồn trong chính sách camera, tạo camera RTSP qua Swagger bằng tài khoản chủ, kiểm tra kết nối rồi thử **Xem trực tiếp** và **Dừng xem** trên web.
- Có thể kiểm tra quyền với tài khoản thứ hai. Chia sẻ hồ sơ trước, quan sát camera chưa xuất hiện, cấp `CAMERA_VIEW`, rồi thử phát và thu hồi quyền trong khi tài khoản đó đang xem. [Các bước khai báo và chạy camera](../guides/CAMERA_STREAMING.md)

| Cấu hình | Vai trò |
| --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Kết nối backend với PostgreSQL. Database mặc định `shealthy_db`, role mặc định `shealthy`. |
| `CAMERA_ENCRYPTION_KEY` | Khóa AES dạng Base64. Giữ giá trị ổn định để đọc lại cấu hình camera đã lưu. |
| `SERVER_PORT`, `CORS_ALLOWED_ORIGINS` | Cổng backend mặc định `8080`. Origin CORS mặc định `http://localhost:5173` cho demo riêng. Web Vite dùng proxy cùng origin trên `5174`. |
| `STREAMING_API_URL`, `STREAMING_HLS_URL`, `STREAMING_INTERNAL_PASSWORD` | Kết nối nội bộ với MediaMTX. Địa chỉ mặc định lần lượt là `127.0.0.1:9997` và `127.0.0.1:8888`. |
| `CAMERA_ALLOWED_IPS`, `CAMERA_ALLOWED_PORTS` | Danh sách IP thiết bị và cổng RTSP được phép. Cổng cho phép mặc định là `554,8322`. |
| `MEDICAL_STORAGE_DIRECTORY` | Đường dẫn kho tệp riêng. Nếu cần đổi, đặt biến tại môi trường tiến trình hoặc qua cấu hình Spring, vì script `.env` chỉ nhận nhóm tên đã khai báo. |

## 7. Kết quả kiểm thử và phạm vi xác minh

| Hạng mục | Kết quả và bằng chứng |
| --- | --- |
| Mã nguồn, backend đang chạy và PostgreSQL cục bộ | Đếm được 108 thao tác HTTP từ 16 controller. OpenAPI cổng `8080` trả HTTP 200 với 100 thao tác ở chế độ gia đình. Truy vấn metadata PostgreSQL 18.7 xác nhận 28 bảng ứng dụng và các migration V1–V8 đã thành công. |
| Kiểm thử backend khi lập tài liệu | Maven Wrapper chạy lại trên H2 trong bộ nhớ. 58 ca đạt, 2 ca MediaMTX native và RTSP giả lập được bỏ qua theo cấu hình mặc định. [Log Maven](../../target/project-status-backend-test.log) |
| Kiểm thử backend đã lưu | Báo cáo ghi nhận 60/60 đạt trên H2 và 60/60 đạt trên PostgreSQL 18 thử nghiệm riêng khi bật hai ca MediaMTX native và RTSP giả lập. JAR đã đóng gói thành công. [Báo cáo camera](CAMERA_STREAMING_REPORT.md#xác-nhận-kiểm-thử-cuối) |
| Build frontend khi lập tài liệu | Kiểm tra TypeScript và build Vite thành công. Bản build kiểm tra xuất riêng dưới `target/`, website cục bộ ở cổng `5174` trả HTTP 200. |
| Kiểm thử Chrome đã lưu | Dev server và build preview đã được thử với Spring Boot thật và H2 riêng. Các ca bao gồm đăng nhập/đăng xuất, xem hồ sơ, CRUD liên hệ, trạng thái rỗng của cảnh báo, quyền camera và giao diện desktop/mobile. [Báo cáo frontend](../../frontend/README.md#kiểm-thử-trước-khi-áp-dụng-thiết-kế-mới-ngày-19112026) |
| Samsung A21 đã kiểm thử | Bản build React phát video thật `640×480` trên Chrome ở `1440×900` và chế độ giả lập `390×844`. Chrome giải mã nhiều khung hình, yêu cầu HLS mang hai header, dừng phiên trả `204`, playlist của phiên đã đóng trả `410`. Login cũng đã được thử ở độ rộng `320px`. [Log Samsung A21](../../target/frontend-browser-a21-live.log) |

Kiểm thử tự động ghi/xóa dữ liệu của cơ sở dữ liệu test. Khi tự chạy `mvnw.cmd test`, dùng H2 mặc định hoặc một PostgreSQL thử nghiệm riêng. Lần kiểm tra metadata ở trên dùng truy vấn chỉ đọc.

## 8. Phần còn thiếu

- **Camera và AI** cần AI Worker, heartbeat và trạng thái giám sát liên tục, phát hiện té ngã hoặc nằm bất động, lưu lịch sử cảnh báo camera và đưa cảnh báo lên web. Kiểm thử A21 xác nhận video phát được trong phiên thử. Các kịch bản mất mạng dài, giám sát liên tục, tải đồng thời và chất lượng phát hiện AI vẫn cần kiểm thử riêng.
- **Thông báo ra thiết bị** cần kênh push, cơ chế đồng ý nhận cuộc gọi, luồng gọi dự phòng, lưu kết quả và kiểm thử nhà cung cấp giả lập. Danh sách liên hệ ưu tiên hiện dùng để tra cứu và quản lý trong ứng dụng.
- **Giao diện nghiệp vụ** còn thiếu đăng ký, tạo/sửa hồ sơ, cấu hình camera, chia sẻ quyền, bệnh án, biểu đồ chỉ số, nhật ký, SOS, sự cố, thông báo, thuốc và tái khám. Các thao tác này hiện thử được qua API theo quyền.
- **Vận hành và mở rộng** cần xác minh triển khai production, chính sách lưu trữ video nếu bổ sung ghi hình, OCR/quét mã độc nếu mở rộng luồng tài liệu, và quy trình riêng cho trẻ em hoặc cơ sở chăm sóc. Ca/bàn giao hiện là tính năng bật bằng cấu hình. [Kế hoạch giám sát tại nhà](../features/CORE_MONITORING.md)
