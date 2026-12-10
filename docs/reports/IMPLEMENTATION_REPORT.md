# Báo cáo triển khai bốn module backend S-Healthy

Ngày 08/11/2026. Triển khai trực tiếp trong project hiện có, giữ monolith/package ứng dụng, opaque Bearer token và phân ca mặc định tắt. Không tạo database vận hành lại, không sửa V1–V3, không clean/xóa target và không triển khai frontend/dịch vụ bên ngoài.

## Giai đoạn 1 — Hồ sơ sức khỏe

**A. Chức năng:** CRUD bệnh nền, tiền sử/điều trị, dị ứng do người dùng ghi nhận. Owner quản lý, người được chia sẻ đọc. Upload metadata/file riêng, tải xuống có xác thực, kiểm tra cùng hồ sơ, loại/dung lượng/chữ ký, chống bản sao cùng SHA-256. Bù file khi rollback DB, xóa vật lý qua hàng đợi retry và dọn UUID mồ côi; API xóa hồ sơ đưa file vào hàng đợi.

**B. Database:** V4 SQL thêm chronic_conditions, medical_histories, medical_allergies, medical_documents, file_deletion_tasks; FK về hồ sơ/tài khoản, lịch sử–tài liệu cùng hồ sơ, UNIQUE profile/hash và storage key, index tra cứu.

**C. API:** 15 thao tác CRUD tại `/profiles/{profileId}/medical/{chronic-conditions|histories|allergies}`; 5 thao tác documents/list/metadata/download/delete. GET dành owner/thành viên, mutation owner. Endpoint/payload đầy đủ tại [HEALTH_MODULES.md](../features/HEALTH_MODULES.md).

**D. File:** 17 file trong `medical`; V4 SQL; cập nhật ProfileService cho vòng đời file, ApiExceptionHandler cho upload, application.properties và .gitignore; MedicalIntegrationTest và lớp hỗ trợ test.

**E. Kiểm thử:** `mvn -o package`, toàn bộ **33 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS; log `target/module-work/phase1.log`. Sau bổ sung rà soát, lớp MedicalIntegrationTest có 5 ca, nằm trong bộ 49 ca chạy lại cả H2/PostgreSQL.

**F. Giới hạn:** chưa OCR/quét mã độc, không public URL; kiểm tra signature không chứng minh nội dung PDF/ảnh an toàn tuyệt đối. Cleanup vật lý là eventual; không báo đã xóa file chỉ vì metadata đã commit. Không suy diễn bệnh/dị ứng.

## Giai đoạn 2 — Chỉ số sức khỏe

**A. Chức năng:** huyết áp hai giá trị, nhịp tim/nhiệt độ một giá trị; CRUD, đo lúc nào/ai nhập/sửa, validation đơn vị/giá trị, lịch sử lọc/phân trang, mới nhất trước, biểu đồ DAY/WEEK/MONTH có ZoneId. Owner/thành viên được nhập; chỉ owner hoặc tác giả còn quyền được sửa/xóa. Trùng hồ sơ/loại/thời điểm bị chặn kể cả đồng thời.

**B. Database:** V5 SQL thêm health_measurements, FK hồ sơ/user, UNIQUE profile/type/measured_at, CHECK định dạng huyết áp/đơn vị và index lịch sử.

**C. API:** POST/GET `/profiles/{profileId}/health-measurements`, GET/PUT/DELETE `/{id}`, GET `/chart`; danh sách có type/from/to/page/size, chart có type/from/to/zoneId/bucket.

**D. File:** 5 file trong `measurement`, V5 SQL và MeasurementIntegrationTest.

**E. Kiểm thử:** `mvn -o package`, toàn bộ **36/36 test**, BUILD SUCCESS; log `target/module-work/phase2.log`. Bao gồm chống nhập trùng đồng thời và người tạo bị thu hồi quyền.

**F. Giới hạn:** không kết luận bệnh. Biên nhập liệu chỉ là validation kỹ thuật; chưa có cảnh báo y khoa tự động. Chart tổng hợp trên khoảng dữ liệu tối đa 367 ngày, chưa tối ưu riêng cho kho phân tích quy mô lớn.

## Giai đoạn 3 — Nhật ký và sự cố

**A. Chức năng:** mở rộng nhật ký cũ với daily-summary theo ngày/ZoneId, trả hasData và nhóm dữ liệu thực. Sự cố có nguồn, mức quan trọng, chuỗi trạng thái, kết quả, lịch sử, bằng chứng cùng hồ sơ và SOS tùy chọn. Request tạo có requestId tùy chọn để chống trùng. Tiếp nhận lặp/đồng thời không thêm thông báo. SOS cũ vẫn độc lập.

**B. Database:** V6 Java migration tìm và mở rộng CHECK kind thông báo hiện có, DDL thêm care_incidents/incident_events/incident_evidence, FK bằng chứng/SOS cùng hồ sơ. Không sửa V3 để đổi CHECK. Thêm các kind INCIDENT_OPENED/INCIDENT_STATUS_CHANGED và dự trù kind lịch nhắc dùng ở giai đoạn 4.

**C. API:** 11 thao tác `/profiles/{profileId}/incidents` (tạo/list/detail/update/delete OPEN/acknowledge/status/history/evidence) và GET `/profiles/{profileId}/diary-entries/daily-summary`. Người có quyền xem/tạo/tiếp nhận; sửa OPEN owner/tác giả; chuyển trạng thái owner/người tiếp nhận; xóa owner khi OPEN; gỡ bằng chứng owner.

**D. File:** 9 file `incident`; Java migration V6 và resource db/ddl/incidents.sql; cập nhật DTO/controller/service nhật ký, enum thông báo, fixture hai lớp test cũ để giữ kiểm thử năm loại cũ khi thêm loại mới; IncidentIntegrationTest.

**E. Kiểm thử:** `mvn -o package`, toàn bộ **40/40 test**, BUILD SUCCESS; log `target/module-work/phase3.log`. Sau bổ sung bằng chứng, lớp IncidentIntegrationTest có 5 ca trong bộ cuối.

**F. Giới hạn:** SYSTEM chỉ entry point Java nội bộ chưa nối worker/AI, HTTP không được giả nguồn hệ thống. Không tự tạo mô tả ngày thiếu dữ liệu. RESOLVED cần kết quả, không dùng ACKNOWLEDGED để báo xử lý xong. Không tự thay trạng thái SOS khi liên kết sự cố.

## Giai đoạn 4 — Nhắc thuốc và tái khám

**A. Chức năng:** lịch thuốc ngày/tuần, nhiều giờ, ZoneId, khoảng ngày, enabled; lịch hôm nay; các lần đến hạn PENDING và xác nhận TAKEN/SKIPPED/NOT_TAKEN. Snapshot tên thuốc/liều và trạng thái xác nhận được giữ khi sửa/ngừng lịch. Tái khám có lịch tương lai, nhắc trước, sửa, hủy, hoàn thành và lịch sử. Scheduler có con trỏ lưu bền, khóa/UNIQUE chống lặp, catch-up và giới hạn batch. Không kết nối dịch vụ ngoài.

**B. Database:** V7 SQL thêm medication_reminders, medication_reminder_times, medication_intake_logs, medical_appointments, appointment_events; FK/UNIQUE/CHECK và index due/history. Occurrence duy nhất theo reminder/scheduled_at; trạng thái xác nhận có actor/time nhất quán.

**C. API:** 8 thao tác thuốc/lịch sử/xác nhận dưới `/profiles/{profileId}`; 8 thao tác tái khám dưới `/profiles/{profileId}/appointments`. Owner quản lý lịch; người được chia sẻ đọc và xác nhận intake; lịch tái khám owner hủy/hoàn thành. Xem đầy đủ trong HEALTH_MODULES.md.

**D. File:** 16 file trong `reminder`, V7 SQL, ReminderIntegrationTest. Test profile tắt trigger scheduler nhưng dùng cùng bộ xử lý và Clock giả; không tắt scheduler mặc định của ứng dụng.

**E. Kiểm thử:** `mvn -o package`, toàn bộ **45/45 test**, BUILD SUCCESS; log `target/module-work/phase4.log`. Kiểm tra cả DST lặp giờ, catch-up, giữ xác nhận, lịch disabled, validation và lịch tái khám gửi đồng thời.

**F. Giới hạn:** nhắc trong database, không push điện thoại/máy tính. Không tự kê đơn/đổi liều/đoán đã dùng thuốc. Một lịch xử lý tối đa 100 lần đến hạn/lượt; backlog còn tiếp tục và mutation trả 409 nếu chưa bắt kịp. Theo ZoneId, giờ gap đẩy tới giờ hợp lệ, giờ overlap chọn offset sớm một lần. Lịch mới không sinh lần dùng thuốc trước lúc tạo; lịch disabled không sinh trong thời gian tắt.

## Kiểm tra cuối cùng

Sau rà soát bổ sung snapshot liều/tên, kiểm tra bù rollback file, bằng chứng chéo hồ sơ và cập nhật mô tả OpenAPI, đã đặt tên schema riêng cho DTO chỉ số/sự cố và thêm một test chống lẫn schema Swagger. Bộ cuối cùng gồm 49 ca:

| Môi trường | Lệnh thực tế | Kết quả |
|---|---|---|
| H2 riêng trong bộ nhớ | `mvn -o package` | **49 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**, đã đóng gói JAR |
| PostgreSQL 18 riêng | `mvn -o test` | **49 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS** |

Mỗi lần chạy đặt rõ TEST_DB_URL, TEST_DB_DRIVER, TEST_DB_USERNAME, TEST_DB_PASSWORD. H2 dùng `jdbc:h2:mem:shealthy_modules_final;MODE=PostgreSQL;DB_CLOSE_DELAY=-1`, driver org.h2.Driver, user sa. PostgreSQL dùng instance mới tại localhost:55449, database `shealthy_modules_test`, user kiểm thử riêng, không dùng `.env` hoặc database vận hành. Scheduler được kiểm thử bằng Clock giả, không phụ thuộc chờ thời gian thực.

Logs: `target/module-work/final-h2.log`, `target/module-work/final-postgres.log`; XML/TXT ở target/surefire-reports. PostgreSQL thử nghiệm đã được dừng sau kiểm thử; thư mục dữ liệu thử và artifact cũ được giữ, không chạy clean. Đã đối chiếu nội dung V1–V3 với bản trước: không thay đổi.

| Lớp test | Số ca cuối |
|---|---:|
| AppTheoDoiSucKhoeApplicationTests | 1 |
| FoundationApiIntegrationTest | 10 |
| CareWorkflowIntegrationTest | 12 |
| FamilyModeIntegrationTest | 4 |
| OpenApiIntegrationTest | 4 |
| MedicalIntegrationTest | 5 |
| MeasurementIntegrationTest | 3 |
| IncidentIntegrationTest | 5 |
| ReminderIntegrationTest | 5 |

## Phạm vi ngoài đợt này

Frontend, camera/video thật, AI, push/FCM/Web Push, OCR/quét mã độc và cảm biến tự động chưa triển khai. File Word trước đợt này chưa tái biên soạn; Markdown hiện tại là nguồn mô tả trạng thái mới. Chưa kiểm thử triển khai nhiều node thực tế hoặc tải lớn; đã kiểm tra các request đồng thời trong integration test trên cả hai database. Không sử dụng dữ liệu sức khỏe thật trong test.

## Danh sách file mới và file chỉnh sửa

Các helper/log trong target/module-work là artifact làm việc, không tham gia runtime.

### File Java mới

- `src/main/java/com/app_theo_doi_suc_khoe/medical/ChronicCondition.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/ChronicConditionRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/FileDeletionRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/FileDeletionTask.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalAllergy.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalAllergyRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalController.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalDocument.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalDocumentController.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalDocumentRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalDocumentService.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalDtos.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalFileCleanup.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalFileStorage.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalHistory.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalHistoryRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/medical/MedicalService.java`
- `src/main/java/com/app_theo_doi_suc_khoe/measurement/HealthMeasurement.java`
- `src/main/java/com/app_theo_doi_suc_khoe/measurement/HealthMeasurementRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/measurement/MeasurementController.java`
- `src/main/java/com/app_theo_doi_suc_khoe/measurement/MeasurementDtos.java`
- `src/main/java/com/app_theo_doi_suc_khoe/measurement/MeasurementService.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/CareIncident.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/CareIncidentRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/IncidentController.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/IncidentDtos.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/IncidentEvent.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/IncidentEventRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/IncidentEvidence.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/IncidentEvidenceRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/incident/IncidentService.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/AppointmentController.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/AppointmentEvent.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/AppointmentEventRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/AppointmentService.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicalAppointment.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicalAppointmentRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicationController.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicationIntake.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicationIntakeRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicationReminder.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicationReminderRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicationService.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicationTime.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/MedicationTimeRepository.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/ReminderDtos.java`
- `src/main/java/com/app_theo_doi_suc_khoe/reminder/ReminderScheduler.java`
- `src/main/java/db/migration/V6__incidents_and_notification_kinds.java`

### Migration/resources/test mới

- `src/main/resources/db/migration/V4__medical_records.sql`
- `src/main/resources/db/migration/V5__health_measurements.sql`
- `src/main/resources/db/ddl/incidents.sql`
- `src/main/resources/db/migration/V7__medication_and_appointments.sql`
- `src/test/java/com/app_theo_doi_suc_khoe/NewModulesTestSupport.java`
- `src/test/java/com/app_theo_doi_suc_khoe/MedicalIntegrationTest.java`
- `src/test/java/com/app_theo_doi_suc_khoe/MeasurementIntegrationTest.java`
- `src/test/java/com/app_theo_doi_suc_khoe/IncidentIntegrationTest.java`
- `src/test/java/com/app_theo_doi_suc_khoe/ReminderIntegrationTest.java`

### File cũ chỉnh sửa

- `src/main/java/com/app_theo_doi_suc_khoe/common/ApiExceptionHandler.java`
- `src/main/java/com/app_theo_doi_suc_khoe/profile/ProfileService.java`
- `src/main/java/com/app_theo_doi_suc_khoe/notification/CareNotification.java`
- `src/main/java/com/app_theo_doi_suc_khoe/diary/CareDiaryDtos.java`
- `src/main/java/com/app_theo_doi_suc_khoe/diary/CareDiaryService.java`
- `src/main/java/com/app_theo_doi_suc_khoe/diary/CareDiaryController.java`
- `src/main/java/com/app_theo_doi_suc_khoe/config/OpenApiConfig.java`
- `src/main/resources/application.properties`
- `src/test/resources/application-test.properties`
- `.gitignore`
- `src/test/java/com/app_theo_doi_suc_khoe/CareWorkflowIntegrationTest.java`
- `src/test/java/com/app_theo_doi_suc_khoe/FamilyModeIntegrationTest.java`
- `src/test/java/com/app_theo_doi_suc_khoe/OpenApiIntegrationTest.java`
- `README.md`
- `docs/api/API.md`
- `docs/architecture/PROJECT_SUMMARY.md`
- `docs/api/SWAGGER.md`
- `docs/features/FAMILY_SCOPE.md`
- `docs/api/CARE_WORKFLOWS.md`

Tài liệu mới: `docs/features/HEALTH_MODULES.md`, `docs/reports/IMPLEMENTATION_REPORT.md`.


## Bổ sung Camera Streaming ngày 13/11/2026

Backend đã thêm MediaMTX/HLS, CAMERA_VIEW, phiên xem ngắn hạn, demo và migration V8. Báo cáo file, lệnh kiểm thử, nguồn giả lập và giới hạn: [CAMERA_STREAMING_REPORT.md](CAMERA_STREAMING_REPORT.md).
