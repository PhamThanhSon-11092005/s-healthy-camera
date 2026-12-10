# Bốn module sức khỏe gia đình — API và quy tắc hiện tại

Cập nhật sau đợt triển khai bốn module. Đây là tài liệu hiện hành bổ sung cho [API nền tảng](../api/API.md). Các bản tổng hợp/Word viết trước đợt này là ảnh chụp phiên bản cũ.

Base URL `/api/v1`; mọi endpoint bên dưới cần opaque Bearer token. Chủ hồ sơ/người thao tác được lấy từ `AccountPrincipal`. Tài nguyên ngoài quyền trả 404; người có quyền xem nhưng không có quyền sửa chỉ số/sự cố nhận 403. Không trả entity trực tiếp. Timestamp ISO-8601 UTC, UUID, lỗi Problem Details. Có phân trang bằng `{items,page,size,totalElements,totalPages}` ở các danh sách lịch sử.

## 1. Hồ sơ sức khỏe và bệnh án

Prefix `/profiles/{profileId}/medical`. Không tạo bảng hồ sơ tổng trùng với `care_profiles`.

| Path | Method | Nội dung | Quyền |
|---|---|---|---|
| `/chronic-conditions` | GET, POST | Danh sách/thêm bệnh nền | GET: owner/thành viên; POST: owner |
| `/chronic-conditions/{id}` | GET, PUT, DELETE | Chi tiết/sửa/xóa | GET: owner/thành viên; sửa/xóa: owner |
| `/histories` và `/histories/{id}` | GET, POST; GET, PUT, DELETE | Tiền sử và điều trị đã ghi nhận | Cùng quy tắc bệnh nền |
| `/allergies` và `/allergies/{id}` | GET, POST; GET, PUT, DELETE | Dị ứng do người dùng khai báo | Cùng quy tắc bệnh nền |
| `/documents` | GET, POST | Danh sách phân trang/tải lên multipart | GET: owner/thành viên; POST: owner |
| `/documents/{id}` | GET, DELETE | Metadata/xóa tài liệu | GET: owner/thành viên; DELETE: owner |
| `/documents/{id}/download` | GET | Tải nội dung qua endpoint có xác thực | Owner/thành viên |

Body bệnh nền:
```json
{"name":"Tên bệnh do gia đình khai báo","diagnosedOn":"2020-01-01","monitoring":true,"notes":"Ghi nhận của gia đình"}
```
Tiền sử dùng `name`, `occurredOn` tùy chọn, `treatment`, `notes`. Dị ứng dùng `allergen`, `allergyType`, `manifestations`, `reportedSeverity`, `notes`. Tên/tác nhân tối đa 160 ký tự; ghi chú/điều trị/biểu hiện tối đa 2000. Ngày được biết không ở tương lai. Không chẩn đoán dị ứng hoặc suy diễn bệnh.

Tải lên: form-data part `file`, tùy chọn query `historyId` thuộc cùng hồ sơ. Chỉ nhận PDF, PNG, JPG/JPEG từ 1 byte đến 10 MB, đối chiếu phần mở rộng và magic bytes; server quyết định MIME. Không hỗ trợ OCR/quét mã độc. Tên tệp chỉ dùng hiển thị/tải xuống; đường dẫn do server tạo bằng UUID trong kho riêng. Không nhận path từ client, không có public URL. Response không có storage key/path/hash. Tệp giống nhau trong một hồ sơ bị chặn 409 theo SHA-256; hai hồ sơ có thể lưu bản sao độc lập.

Kho cấu hình bằng `app.medical.storage-directory` hoặc biến môi trường `MEDICAL_STORAGE_DIRECTORY`, mặc định `.shealthy-storage`, đã bỏ qua Git. Phải dùng thư mục riêng của ứng dụng. Script nạp `.env` có allowlist nên đặt biến này ở môi trường tiến trình/Run Configuration hoặc cấu hình properties, không tự thêm tên biến ngoài allowlist vào `.env`.

Luồng nhất quán file/database:

- Upload ghi tệp tạm rồi chuyển thành tên UUID; nếu transaction database rollback, tệp được xóa bù. Nếu quá trình chết giữa ghi file và commit, bộ dọn tìm tệp mồ côi cũ hơn một ngày trong kho riêng.
- Xóa metadata ghi `file_deletion_tasks` trong cùng transaction; bộ dọn xóa tệp sau đó và thử lại nếu I/O thất bại. Đổi chế độ gia đình không xóa tài liệu.
- Xóa hồ sơ qua API đưa tài liệu vào hàng đợi trước khi cascade metadata. Xóa tiền sử gỡ liên kết `historyId`, không xóa tệp bệnh án.
- Tải xuống kiểm tra quyền trước khi đọc tệp, trả attachment và no-store. Lỗi kho tệp trả 503, không trả đường dẫn nội bộ.

## 2. Chỉ số sức khỏe

Prefix `/profiles/{profileId}/health-measurements`.

| Method | Path | Nội dung |
|---|---|---|
| POST, GET | prefix | Nhập/lịch sử |
| GET, PUT, DELETE | `/{id}` | Chi tiết/sửa/xóa |
| GET | `/chart` | Tổng hợp dữ liệu biểu đồ |

Owner/thành viên được xem và nhập. Chỉ owner hoặc người tạo **vẫn còn quyền hồ sơ** được sửa/xóa; thành viên khác 403, người đã bị thu hồi 404. Quy tắc này khác nhật ký cũ, nơi thành viên vẫn sửa được bản ghi của nhau.

```json
{"type":"BLOOD_PRESSURE","value":120,"secondaryValue":80,"unit":"mmHg","measuredAt":"2026-11-07T01:00:00Z","notes":"Dữ liệu thử"}
```

`BLOOD_PRESSURE`: hai giá trị, đơn vị `mmHg`; tâm trương > 0 và không lớn hơn tâm thu. `HEART_RATE`: một giá trị, đơn vị `bpm`. `TEMPERATURE`: một giá trị, đơn vị `C`. Biên nhập liệu kỹ thuật: huyết áp chính 1–500, nhịp tim 1–400, nhiệt độ 20–50; tối đa hai chữ số thập phân. Đây **không phải ngưỡng bình thường/chẩn đoán**. Không tự kết luận bệnh từ các giá trị này. Thời điểm đo không ở tương lai. Cặp `(profileId,type,measuredAt)` duy nhất; tạo trùng trả 409, kể cả hai request đồng thời.

GET lịch sử hỗ trợ `type`, `from`, `to` (bao gồm hai đầu), `page`, `size`; mới nhất trước. Chart yêu cầu `type`, `from`, `to` dạng ngày, tùy chọn `zoneId` mặc định `Asia/Ho_Chi_Minh`, `bucket=DAY|WEEK|MONTH`. Khoảng tối đa 367 ngày. Response gồm loại, đơn vị, múi giờ và các điểm `{bucketStart,count,average,secondaryAverage}`; tuần bắt đầu thứ Hai. Chỉ trả bucket có dữ liệu, không điền giá trị giả cho ngày trống. Hiện tổng hợp từ bản ghi trong khoảng, chưa có kho dữ liệu/phân tích chuyên dụng cho lưu lượng lớn.

## 3. Tổng hợp nhật ký và sự cố

### Tổng hợp từ nhật ký hiện có

`GET /profiles/{profileId}/diary-entries/daily-summary?date=2026-11-07&zoneId=Asia/Ho_Chi_Minh`.

Response có `date`, `zoneId`, `hasData`, `totalEntries`, `entries` nhóm theo `MEAL/SLEEP/ACTIVITY/CONDITION/OTHER`, cùng `recordedBy`. Ranh giới ngày là nửa đêm theo múi giờ được chọn đến nửa đêm ngày sau, đầu gồm/cuối không gồm. Ngày trống trả `hasData=false`, số 0 và các nhóm rỗng; không suy diễn ăn/ngủ/an toàn. API CRUD nhật ký cũ được giữ.

### Sự cố

Prefix `/profiles/{profileId}/incidents`.

| Method | Path | Quy tắc |
|---|---|---|
| POST, GET | prefix | Người có quyền tạo/xem; danh sách lọc status/type/from/to và phân trang |
| GET | `/{id}` | Chi tiết |
| PUT | `/{id}` | Owner hoặc người ghi nhận còn quyền, chỉ khi OPEN |
| DELETE | `/{id}` | Owner, chỉ OPEN; đã xử lý giữ lịch sử |
| POST | `/{id}/acknowledge` | Tiếp nhận một lần, gọi lại không gửi trùng |
| PUT | `/{id}/status` | Chuyển trạng thái/ghi kết quả |
| GET | `/{id}/history` | Lịch sử xử lý phân trang |
| GET, POST | `/{id}/evidence` | Danh sách/liên kết tài liệu đã tải lên cùng hồ sơ |
| DELETE | `/{id}/evidence/{documentId}` | Owner gỡ liên kết, không xóa tệp gốc |

```json
{"title":"Tình huống té ngã minh họa","type":"FALL","description":"Dấu hiệu do người thân ghi nhận","occurredAt":"2026-11-07T01:00:00Z","location":"Phòng khách","important":true,"notes":"Dữ liệu thử","requestId":"b3d8b136-dbd7-4386-80fc-2f64735f1cf7"}
```

Type: `FALL`, `IMMOBILITY`, `HEALTH`, `OTHER`. Tiêu đề tối đa 160, mô tả/kết quả 4000, vị trí 300, ghi chú 2000. Thời điểm không ở tương lai. `requestId` tùy chọn để chặn request tạo trùng trong cùng hồ sơ. `sosId` tùy chọn, phải cùng hồ sơ và không được gắn với hai sự cố. `source` HTTP chỉ cho `MANUAL` hoặc bỏ trống. `recordSystem` là entry point Java nội bộ, không phải endpoint công khai; chưa tích hợp AI/worker bên ngoài.

Luồng: `OPEN → ACKNOWLEDGED → IN_PROGRESS → RESOLVED → CLOSED`. Phải tiếp nhận qua endpoint acknowledge; không nhảy trạng thái. Chỉ owner hoặc người tiếp nhận còn quyền được chuyển trạng thái. Khi RESOLVED cần `result` không trắng; kết quả được giữ khi CLOSED. Body chuyển trạng thái:

```json
{"status":"RESOLVED","result":"Gia đình đã kiểm tra và ghi nhận kết quả xử lý","notes":"Ghi chú của người thao tác"}
```

Sự cố `important=true` tạo thông báo `INCIDENT_OPENED`, thay trạng thái tạo `INCIDENT_STATUS_CHANGED`. Lock hồ sơ và transaction giữ lịch sử/thông báo nhất quán; tiếp nhận lặp không tạo trùng. Bằng chứng tái sử dụng tài liệu bệnh án có quyền, không public URL. SOS vẫn có OPEN/ACKNOWLEDGED riêng; đọc thông báo, tiếp nhận SOS, xử lý và giải quyết sự cố là các thao tác khác nhau.

## 4. Nhắc uống thuốc

Prefix `/profiles/{profileId}`.

| Method | Path | Nội dung/quyền |
|---|---|---|
| POST, GET | `/medication-reminders` | Owner tạo; owner/thành viên xem |
| GET, PUT, DELETE | `/medication-reminders/{id}` | Owner sửa/ngừng; thành viên chỉ xem |
| GET | `/medication-reminders/today` | Các giờ nhắc hôm nay theo múi giờ từng lịch |
| GET | `/medication-intakes` | Lịch sử phân trang, lọc reminderId/from/to |
| GET | `/medication-intakes/{id}` | Chi tiết lần nhắc trong hồ sơ đang truy cập |
| PUT | `/medication-intakes/{id}/confirmation` | Người có quyền xác nhận lần nhắc đã đến hạn |

```json
{"medicineName":"Tên thuốc do người dùng nhập","dosage":"Liều ghi nhận theo đơn","instructions":"Hướng dẫn đã có","startsOn":"2026-11-09","endsOn":"2026-12-09","zoneId":"Asia/Ho_Chi_Minh","frequency":"DAILY","times":["08:00","20:00"],"enabled":true}
```

WEEKLY yêu cầu `weekdays`, ví dụ `["MONDAY","FRIDAY"]`. Tối đa 12 giờ/lịch, không trùng, chính xác đến phút. Múi giờ dùng ZoneId IANA. Ngày kết thúc bao gồm ngày đó. Khi tạo hoặc thay giờ, lịch tương lai bắt đầu từ thời điểm lưu; không tự sinh các lần dùng thuốc từ trước khi lịch được tạo hoặc trong thời gian lịch đã tắt.

Scheduler mỗi 30 giây, xử lý các con trỏ `nextDueAt` đã lưu. Mỗi lần xử lý tối đa 100 lần đến hạn/lịch rồi tiếp tục lượt sau. Transaction cùng khóa hồ sơ/reminder và UNIQUE `(reminder_id,scheduled_at)` bảo đảm không tạo thông báo trùng khi chạy lại/đồng thời. Gián đoạn server được xử lý bù từ con trỏ cũ. Nếu backlog chưa xử lý hết thì sửa/ngừng trả 409, chờ scheduler bắt kịp để không làm mất lần nhắc cũ.

Theo quy tắc ZoneId, giờ DST không tồn tại được đẩy tới giờ hợp lệ tiếp theo; giờ lặp chọn offset sớm và chỉ một lần nhắc cho giờ địa phương đó. Lịch disabled không sinh lần nhắc. DELETE là ngừng/xóa mềm để giữ lịch sử; history vẫn có snapshot tên thuốc/liều tại lúc phát sinh.

Mỗi lần đến hạn tạo `PENDING`, sau đó xác nhận `TAKEN`, `SKIPPED`, `NOT_TAKEN`. Gọi lại cùng trạng thái giữ nguyên người/thời điểm; không cho trạng thái khác ghi đè kết quả đã xác nhận. `today` có thể trả `UPCOMING`, `intakeId=null` khi chưa phát sinh lần đến hạn; xác nhận dùng ID ở lịch sử/lần nhắc PENDING sau khi scheduler xử lý.

```json
{"status":"TAKEN","notes":"Người thân xác nhận"}
```

Không tự kê đơn, thay liều hoặc suy ra đã uống từ việc đọc thông báo/camera. `MEDICATION_DUE.resourceId` là ID intake.

## 5. Tái khám

Prefix `/profiles/{profileId}/appointments`; owner quản lý, người được chia sẻ được đọc.

| Method | Path | Nội dung |
|---|---|---|
| POST, GET | prefix | Tạo/danh sách phân trang; lọc status/from/to |
| GET | `/upcoming` | Lịch SCHEDULED từ hiện tại trở đi |
| GET, PUT, DELETE | `/{id}` | Chi tiết/sửa/hủy; không xóa lịch sử |
| PUT | `/{id}/status` | CANCELLED hoặc COMPLETED |
| GET | `/{id}/history` | Lịch sử tạo/sửa/hủy/hoàn thành |

```json
{"appointmentAt":"2026-11-20T02:00:00Z","zoneId":"Asia/Ho_Chi_Minh","facility":"Cơ sở theo người dùng khai báo","specialty":"Chuyên khoa","doctor":"Bác sĩ nếu biết","purpose":"Nội dung tái khám","notes":"Ghi chú","remindBeforeMinutes":60}
```

Tạo/sửa lịch ở tương lai, nhắc trước 0–10080 phút. Scheduler lưu `reminderSentAt` cùng transaction tạo `APPOINTMENT_DUE` để không gửi trùng. Đổi giờ hoặc số phút nhắc trước đặt lại mốc gửi cho lần hẹn đã sửa; sửa ghi chú đơn thuần không gửi lại. Chỉ SCHEDULED chuyển CANCELLED/COMPLETED; hoàn thành không trước giờ hẹn. Gọi lại cùng trạng thái không thêm lịch sử. Resource ID thông báo là ID lịch hẹn.

## 6. Cấu hình, migration và giới hạn

- V4 SQL: `chronic_conditions`, `medical_histories`, `medical_allergies`, `medical_documents`, `file_deletion_tasks`.
- V5 SQL: `health_measurements`.
- V6 Java migration tại `src/main/java/db/migration`, DDL tại `db/ddl/incidents.sql`: mở rộng CHECK loại thông báo và thêm `care_incidents`, `incident_events`, `incident_evidence`. Java migration tìm tên CHECK thực tế để tương thích PostgreSQL/H2, không chỉnh V3.
- V7 SQL: `medication_reminders`, `medication_reminder_times`, `medication_intake_logs`, `medical_appointments`, `appointment_events`.
- V1–V3 không sửa; `ddl-auto=validate`, opaque token và cờ phân ca mặc định false được giữ. Tổng 26 bảng ứng dụng.
- `app.reminders.scheduler-enabled` mặc định true; `app.reminders.check-delay` mặc định PT30S. Test tắt trigger tự động và dùng Clock giả lập, vẫn gọi cùng bộ xử lý lịch. File cleanup mặc định mỗi phút, test dùng lịch dài và gọi thủ công.
- Thông báo chỉ lưu database, chưa FCM/Web Push/SMS/cuộc gọi. Chưa video, AI, OCR hoặc frontend. Không dùng kết quả nhập liệu/cảnh báo để tự kết luận bệnh.

Kết quả chạy thực tế và danh sách thay đổi xem [IMPLEMENTATION_REPORT.md](../reports/IMPLEMENTATION_REPORT.md). File Word tạo trước đợt bốn module chưa được tái biên soạn và không phải mô tả hiện trạng mới nhất.


## Danh sách thao tác mới trích từ controller

| Method | Path | Controller |
|---|---|---|
| GET | `/api/v1/profiles/{profileId}/diary-entries/daily-summary` | CareDiaryController |
| POST | `/api/v1/profiles/{profileId}/incidents` | IncidentController |
| GET | `/api/v1/profiles/{profileId}/incidents` | IncidentController |
| GET | `/api/v1/profiles/{profileId}/incidents/{id}` | IncidentController |
| PUT | `/api/v1/profiles/{profileId}/incidents/{id}` | IncidentController |
| DELETE | `/api/v1/profiles/{profileId}/incidents/{id}` | IncidentController |
| POST | `/api/v1/profiles/{profileId}/incidents/{id}/acknowledge` | IncidentController |
| PUT | `/api/v1/profiles/{profileId}/incidents/{id}/status` | IncidentController |
| GET | `/api/v1/profiles/{profileId}/incidents/{id}/history` | IncidentController |
| GET | `/api/v1/profiles/{profileId}/incidents/{id}/evidence` | IncidentController |
| POST | `/api/v1/profiles/{profileId}/incidents/{id}/evidence` | IncidentController |
| DELETE | `/api/v1/profiles/{profileId}/incidents/{id}/evidence/{documentId}` | IncidentController |
| GET | `/api/v1/profiles/{profileId}/health-measurements` | MeasurementController |
| GET | `/api/v1/profiles/{profileId}/health-measurements/{id}` | MeasurementController |
| POST | `/api/v1/profiles/{profileId}/health-measurements` | MeasurementController |
| PUT | `/api/v1/profiles/{profileId}/health-measurements/{id}` | MeasurementController |
| DELETE | `/api/v1/profiles/{profileId}/health-measurements/{id}` | MeasurementController |
| GET | `/api/v1/profiles/{profileId}/health-measurements/chart` | MeasurementController |
| GET | `/api/v1/profiles/{profileId}/medical/chronic-conditions` | MedicalController |
| GET | `/api/v1/profiles/{profileId}/medical/chronic-conditions/{id}` | MedicalController |
| POST | `/api/v1/profiles/{profileId}/medical/chronic-conditions` | MedicalController |
| PUT | `/api/v1/profiles/{profileId}/medical/chronic-conditions/{id}` | MedicalController |
| DELETE | `/api/v1/profiles/{profileId}/medical/chronic-conditions/{id}` | MedicalController |
| GET | `/api/v1/profiles/{profileId}/medical/histories` | MedicalController |
| GET | `/api/v1/profiles/{profileId}/medical/histories/{id}` | MedicalController |
| POST | `/api/v1/profiles/{profileId}/medical/histories` | MedicalController |
| PUT | `/api/v1/profiles/{profileId}/medical/histories/{id}` | MedicalController |
| DELETE | `/api/v1/profiles/{profileId}/medical/histories/{id}` | MedicalController |
| GET | `/api/v1/profiles/{profileId}/medical/allergies` | MedicalController |
| GET | `/api/v1/profiles/{profileId}/medical/allergies/{id}` | MedicalController |
| POST | `/api/v1/profiles/{profileId}/medical/allergies` | MedicalController |
| PUT | `/api/v1/profiles/{profileId}/medical/allergies/{id}` | MedicalController |
| DELETE | `/api/v1/profiles/{profileId}/medical/allergies/{id}` | MedicalController |
| POST | `/api/v1/profiles/{profileId}/medical/documents` | MedicalDocumentController |
| GET | `/api/v1/profiles/{profileId}/medical/documents` | MedicalDocumentController |
| GET | `/api/v1/profiles/{profileId}/medical/documents/{id}` | MedicalDocumentController |
| GET | `/api/v1/profiles/{profileId}/medical/documents/{id}/download` | MedicalDocumentController |
| DELETE | `/api/v1/profiles/{profileId}/medical/documents/{id}` | MedicalDocumentController |
| POST | `/api/v1/profiles/{profileId}/appointments` | AppointmentController |
| GET | `/api/v1/profiles/{profileId}/appointments` | AppointmentController |
| GET | `/api/v1/profiles/{profileId}/appointments/upcoming` | AppointmentController |
| GET | `/api/v1/profiles/{profileId}/appointments/{id}` | AppointmentController |
| PUT | `/api/v1/profiles/{profileId}/appointments/{id}` | AppointmentController |
| PUT | `/api/v1/profiles/{profileId}/appointments/{id}/status` | AppointmentController |
| DELETE | `/api/v1/profiles/{profileId}/appointments/{id}` | AppointmentController |
| GET | `/api/v1/profiles/{profileId}/appointments/{id}/history` | AppointmentController |
| GET | `/api/v1/profiles/{profileId}/medication-reminders` | MedicationController |
| GET | `/api/v1/profiles/{profileId}/medication-reminders/{id}` | MedicationController |
| POST | `/api/v1/profiles/{profileId}/medication-reminders` | MedicationController |
| PUT | `/api/v1/profiles/{profileId}/medication-reminders/{id}` | MedicationController |
| DELETE | `/api/v1/profiles/{profileId}/medication-reminders/{id}` | MedicationController |
| GET | `/api/v1/profiles/{profileId}/medication-reminders/today` | MedicationController |
| GET | `/api/v1/profiles/{profileId}/medication-intakes` | MedicationController |
| GET | `/api/v1/profiles/{profileId}/medication-intakes/{id}` | MedicationController |
| PUT | `/api/v1/profiles/{profileId}/medication-intakes/{id}/confirmation` | MedicationController |
