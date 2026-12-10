> **Cập nhật Camera Streaming 13/11/2026:** Đã bổ sung HLS qua MediaMTX, quyền CAMERA_VIEW, phiên xem ngắn hạn, API trạng thái và demo có xác thực. Xem [triển khai camera hiện tại](../guides/CAMERA_STREAMING.md) và báo cáo kiểm thử đi kèm. Các mô tả camera chỉ có CRUD bên dưới phản ánh giai đoạn trước cập nhật này. Chưa có WebRTC/AI, chưa xác nhận camera vật lý.

# Tổng hợp hiện trạng S-Healthy sau bốn module sức khỏe

Ngày cập nhật: **13/11/2026**. Tài liệu phản ánh mã đã build/test; phạm vi sản phẩm ở [FAMILY_SCOPE.md](../features/FAMILY_SCOPE.md), API mới ở [HEALTH_MODULES.md](../features/HEALTH_MODULES.md), bằng chứng và file thay đổi ở [IMPLEMENTATION_REPORT.md](../reports/IMPLEMENTATION_REPORT.md).

## 1. Mục tiêu và trạng thái

S-Healthy phục vụ gia đình theo dõi người thân lớn tuổi. Chủ hồ sơ tạo/chia sẻ thông tin; người thân cùng ghi nhật ký, nhập chỉ số, tiếp nhận sự cố và xác nhận các lần nhắc. Người lớn tuổi là đối tượng hồ sơ, không bắt buộc có tài khoản để được theo dõi.

Đã có backend REST API, **đã có demo video HLS có xác thực; chưa có giao diện sản phẩm hoàn chỉnh, AI hoặc push tới thiết bị**. Thông báo hiện được lưu trong database và lấy qua API. Chăm sóc trẻ em và nghiệp vụ bệnh viện/viện dưỡng lão là mở rộng; phân ca/bàn giao tắt mặc định.

Quy mô hiện tại: **111 file Java chính** (110 dưới package ứng dụng và một Java migration), **16 controller** trong mã, **108 thao tác HTTP**, **28 bảng ứng dụng**, **8 phiên bản Flyway**. Gia đình mặc định cung cấp **100 thao tác**, tắt 8 thao tác ca/bàn giao. Bộ cũ có 49 ca; bổ sung 9 test tích hợp camera và 2 native/synthetic test opt-in. Kết quả mới ở CAMERA_STREAMING_REPORT.md.

## 2. Công nghệ và kiến trúc

Java 21, Spring Boot 4.1.2, Spring Web MVC, Spring Security, Spring Data JPA/Hibernate, PostgreSQL, Flyway và springdoc OpenAPI 3.2.0. Maven build; H2 chế độ PostgreSQL và PostgreSQL thật riêng được dùng kiểm thử. Không thêm dependency ngoài hoặc thay kiến trúc khi xây bốn module.

Luồng request: client/Swagger → BearerAuthenticationFilter → Controller/DTO validation → Service/quyền/transaction → Repository → PostgreSQL → Response DTO. Ứng dụng đơn khối chia theo nghiệp vụ. Flyway quản lý schema; Hibernate giữ `ddl-auto=validate`.

Package gốc `com.app_theo_doi_suc_khoe`. Entry point `AppTheoDoiSucKhoeApplication`. Maven coordinates `com.app_theo_doi_suc_khoe:App_theo_doi_suc_khoe:0.0.1-SNAPSHOT`.

## 3. Các module đang có

| Package | Trách nhiệm và hiện trạng |
|---|---|
| auth | Đăng ký/đăng nhập, BCrypt, opaque token, phiên 12 giờ, đăng xuất, dọn phiên hết hạn |
| profile | Hồ sơ, địa chỉ, liên hệ hỗ trợ; xóa hồ sơ cascade, đưa tệp bệnh án vào hàng đợi dọn |
| sharing | Chia sẻ theo email tài khoản đã đăng ký; ProfileAccessService kiểm tra và khóa hồ sơ |
| diary | CRUD nhật ký cũ; daily-summary tổng hợp theo ngày và múi giờ, không suy diễn dữ liệu thiếu |
| sos | SOS thủ công OPEN/ACKNOWLEDGED, ghi người/thời điểm tiếp nhận, gọi lại không gửi trùng |
| notification | Thông báo riêng người nhận; gia đình lọc loại ca/bàn giao trước phân trang |
| camera | Cấu hình owner-only; nguồn MediaMTX/HLS, quyền CAMERA_VIEW, phiên và demo; trạng thái thực qua /status |
| medical | Bệnh nền, tiền sử/điều trị, dị ứng, tài liệu và lưu trữ/tải xuống có quyền |
| measurement | CRUD huyết áp, nhịp tim, nhiệt độ; lịch sử, lọc, phân trang, biểu đồ tổng hợp |
| incident | Sự cố, trạng thái, kết quả/lịch sử, liên kết SOS và bằng chứng cùng hồ sơ |
| reminder | Lịch thuốc, các giờ nhắc, intake logs, lịch tái khám, lịch sử và scheduler |
| shift | Ca/bàn giao cũ, chỉ đăng ký API khi bật phần mở rộng |
| config/common | Security/CORS/OpenAPI, cờ chức năng, Clock, entity chung, lỗi và phân trang |

## 4. Quyền và quy tắc chính

| Hành động | Chủ hồ sơ | Thành viên còn quyền |
|---|---|---|
| Đọc hồ sơ, nhật ký, sức khỏe/bệnh án, chỉ số, sự cố, lịch | Có | Có, trừ cấu hình camera |
| Sửa hồ sơ/địa chỉ/liên hệ/chia sẻ/camera | Có | Không |
| Sửa bệnh nền, tiền sử, dị ứng, tài liệu | Có | Không |
| Tạo chỉ số | Có | Có |
| Sửa/xóa chỉ số | Có | Chỉ bản ghi mình tạo |
| Sửa/xóa nhật ký cũ | Có | Có, kể cả bản ghi người khác |
| Tạo sự cố/tiếp nhận SOS hoặc sự cố | Có | Có |
| Sửa thông tin sự cố OPEN | Có | Chỉ người tạo |
| Xóa sự cố | Chỉ OPEN | Không |
| Chuyển trạng thái xử lý | Có, theo đúng bước | Chỉ người tiếp nhận |
| Tạo/sửa/ngừng lịch thuốc, quản lý tái khám | Có | Không |
| Xác nhận intake | Có | Có, không ghi đè xác nhận đã có |
| Thông báo | Chỉ của mình | Chỉ của mình |

Người ngoài phạm vi nhận 404; thiếu/sai/hết hạn token 401. Người được đọc nhưng không được sửa bản ghi chỉ số/sự cố nhận 403. Actor lấy từ token. Bị thu hồi quyền thì người tạo chỉ số cũng mất quyền sửa. Thu hồi không xóa nhật ký hoặc các lịch sử y tế, nhưng xóa thông báo của thành viên thuộc hồ sơ theo hành vi đã có.

Sự cố đi đúng OPEN → ACKNOWLEDGED → IN_PROGRESS → RESOLVED → CLOSED; RESOLVED cần kết quả. SOS và đánh dấu đọc vẫn độc lập. Xác nhận intake TAKEN/SKIPPED/NOT_TAKEN là người dùng ghi nhận, không do camera hoặc đọc thông báo suy ra.

## 5. Dữ liệu và migration

Các bảng dùng UUID và created_at/updated_at. Những quan hệ cần kiểm tra cùng hồ sơ có khóa ngoại ghép; lịch sử và biểu đồ có index. Tệp ở kho riêng, metadata ở PostgreSQL, không lưu path client gửi.

| Phiên bản | Bảng/chức năng |
|---|---|
| V1 SQL | users, auth_sessions, care_profiles, monitoring_addresses, emergency_contacts, cameras |
| V2 SQL | care_diary_entries |
| V3 SQL | profile_caregivers, sos_requests, care_shifts, care_handovers, care_notifications |
| V4 SQL | chronic_conditions, medical_histories, medical_allergies, medical_documents, file_deletion_tasks |
| V5 SQL | health_measurements |
| V6 Java + DDL | care_incidents, incident_events, incident_evidence; mở rộng CHECK kind thông báo |
| V7 SQL | medication_reminders, medication_reminder_times, medication_intake_logs, medical_appointments, appointment_events |

V1–V3 đối chiếu bản trước không đổi. V6 dùng Java migration ở `src/main/java/db/migration` vì tên CHECK cũ tự sinh khác giữa PostgreSQL và H2; DDL sự cố ở `src/main/resources/db/ddl/incidents.sql`. Không tạo lại database hoặc dùng ddl-auto=create.

Upload có tệp tạm/chuyển UUID và bù nếu transaction rollback. Xóa metadata/hồ sơ đưa khóa lưu trữ vào file_deletion_tasks để xóa sau và retry; dọn UUID mồ côi cũ hơn một ngày trong kho riêng. Đây là eventual cleanup; không coi commit DB là bằng chứng tệp vật lý đã xóa ngay. Chưa có quét mã độc/OCR.

## 6. API và dữ liệu giao tiếp

Prefix `/api/v1`; opaque Bearer token; UUID; JSON UTF-8; ngày `yyyy-MM-dd`, timestamp ISO-8601 UTC. Ngày tổng hợp và biểu đồ có múi giờ được chọn; lịch thuốc có ZoneId của từng lịch. PUT thay toàn bộ DTO, không PATCH.

API nền tảng tại [API.md](../api/API.md) và [CARE_WORKFLOWS.md](../api/CARE_WORKFLOWS.md). **54 thao tác mới** và payload tại [HEALTH_MODULES.md](../features/HEALTH_MODULES.md), gồm:

- `/profiles/{profileId}/medical/...`: bệnh nền, tiền sử, dị ứng, documents/download.
- `/profiles/{profileId}/health-measurements`: CRUD, lịch sử, `/chart`.
- `/profiles/{profileId}/diary-entries/daily-summary`: tổng hợp dữ liệu hiện có.
- `/profiles/{profileId}/incidents`: CRUD OPEN, acknowledge, status, history và evidence.
- `/profiles/{profileId}/medication-reminders`, `/medication-intakes`: lịch và xác nhận.
- `/profiles/{profileId}/appointments`: lịch, upcoming, status và history.

Lịch sử trả `{items,page,size,totalElements,totalPages}`, page từ 0, size 1–100 mặc định 20. Một số danh mục nhỏ trả mảng. HTTP 201 tạo, 200 đọc/sửa, 204 xóa/ngừng, 400 validation, 401 xác thực, 403 bị từ chối, 404 không có/ngoài quyền/route tắt, 409 trùng/xung đột, 413 quá dung lượng, 503 kho tệp không khả dụng. Lỗi được xử lý thống nhất qua Problem Details.

## 7. Scheduler và thông báo

Lịch ngày/tuần, tối đa 12 giờ không trùng, timezone hợp lệ. Con trỏ nextDueAt được lưu, xử lý tối đa 100 lần đến hạn/lịch/lượt, catch-up từ con trỏ sau gián đoạn. UNIQUE(reminder_id,scheduled_at), khóa hồ sơ và reminder giữ occurrence/thông báo trong transaction. Xác nhận không bị lần chạy scheduler sau ghi đè. Lịch disabled không sinh lần nhắc; DELETE xóa mềm, giữ snapshot tên thuốc/liều trong intake history.

Lịch tái khám có reminderAt và reminderSentAt; khóa hồ sơ và transaction ngăn gửi trùng. SCHEDULED mới được hủy/hoàn thành; không hoàn thành trước giờ hẹn. Xem đầy đủ DST, backlog, thay lịch và xác nhận trong HEALTH_MODULES.md.

Kind hiện có: SOS_REQUESTED, SOS_ACKNOWLEDGED, SHIFT_ASSIGNED, HANDOVER_SUBMITTED, HANDOVER_ACCEPTED, INCIDENT_OPENED, INCIDENT_STATUS_CHANGED, MEDICATION_DUE, APPOINTMENT_DUE. Resource ID là SOS, ca, ca nguồn, sự cố, intake hoặc lịch hẹn theo kind. Thông báo database chưa phải push đã đến thiết bị.

## 8. Chạy và cấu hình

Trong thư mục có pom.xml:

```powershell
.\scripts\initialize-local-env.ps1
docker compose up -d db
.\scripts\start-backend.ps1
```

Có thể dùng PostgreSQL cài sẵn thay Docker. Cần JDK 21, Maven/Wrapper, database và các biến DB_URL/DB_USERNAME/DB_PASSWORD/CAMERA_ENCRYPTION_KEY. Giữ khóa camera để đọc dữ liệu cũ. Spring Boot không tự nạp .env khi bấm Run trực tiếp IntelliJ.

API mặc định http://localhost:8080/api/v1; Swagger http://localhost:8080/swagger-ui.html; OpenAPI http://localhost:8080/v3/api-docs. Swagger Authorize chỉ dán token.

| Cấu hình | Giá trị mặc định/ý nghĩa |
|---|---|
| app.features.institutional-care-enabled | false; bật true rồi restart nếu cần phần mở rộng |
| app.medical.storage-directory | .shealthy-storage; kho riêng, ngoài thư mục public |
| multipart max-file-size/max-request-size | 10MB/12MB |
| app.reminders.scheduler-enabled | true, test tắt trigger tự động |
| app.reminders.check-delay | PT30S |
| app.medical.cleanup-delay | PT1M |
| CORS_ALLOWED_ORIGINS | http://localhost:5173 |

Không thêm dịch vụ bên ngoài hoặc thông tin xác thực FCM/Web Push trong đợt này.

## 9. Kiểm thử và build

Mỗi giai đoạn đã chạy lại toàn bộ test và package, không clean: 33 → 36 → 40 → 45 test. Sau rà soát bổ sung đạt **49/49 trên H2**, `mvn -o package` thành công. Sau đó cùng bộ **49/49 trên PostgreSQL 18 riêng**, `mvn -o test` thành công. Lệnh, môi trường và logs tại IMPLEMENTATION_REPORT.md.

Kiểm tra gồm CRUD/quyền, dữ liệu sai/trùng, tệp riêng và rollback, tổng hợp ranh giới ngày, trạng thái sự cố, SOS độc lập, tạo chỉ số đồng thời, tiếp nhận đồng thời, gửi nhắc lặp/đồng thời, DST và catch-up. PostgreSQL thử nghiệm dùng database và tiến trình riêng, không dữ liệu vận hành; đã dừng sau kiểm thử. Không xóa target/artifact cũ.

## 10. Giới hạn và bước tiếp theo

Đã có demo HLS và kiểm thử RTSP giả lập; chưa xác nhận camera vật lý, chưa có frontend sản phẩm, AI hoặc push thiết bị. Chưa OCR/quét mã độc, cảm biến đo tự động, tự chẩn đoán hoặc kê đơn. Biên chỉ số là validation kỹ thuật, không ngưỡng bình thường/y khoa. SYSTEM chỉ là entry point nội bộ chưa kết nối worker.

Kho tài liệu cần sao lưu cùng metadata và cấu hình. Các ứng dụng triển khai thật còn cần thiết kế vận hành, giám sát scheduler, chính sách lưu tệp, đánh giá tải biểu đồ và kênh gửi thiết bị. File Word trước đợt bốn module là snapshot phiên bản cũ; không dùng nó để xác định chức năng mới.
