# API luồng gia đình và module mở rộng hiện có

> **Cập nhật bốn module:** đã có hồ sơ sức khỏe/tệp bệnh án, chỉ số, tổng hợp nhật ký, sự cố, nhắc thuốc và tái khám. API hiện hành và quy tắc chi tiết: [HEALTH_MODULES.md](../features/HEALTH_MODULES.md); bằng chứng kiểm thử: [IMPLEMENTATION_REPORT.md](../reports/IMPLEMENTATION_REPORT.md). Camera/AI, frontend và push thiết bị chưa có.


Phạm vi sản phẩm: [gia đình theo dõi người thân lớn tuổi](../features/FAMILY_SCOPE.md). Phần dùng cho gia đình hiện gồm chia sẻ hồ sơ, nhật ký sinh hoạt đơn giản, SOS và thông báo trong ứng dụng. Ví dụ hai người thân: [family-workflows.http](http/family-workflows.http).

**Phân ca/bàn giao là phần mở rộng, mặc định tắt** bằng `app.features.institutional-care-enabled=false`. Không đăng ký route hoặc nhóm Swagger cho module này; request đã xác thực trả 404. Thông báo ca/bàn giao bị lọc khỏi danh sách gia đình nhưng vẫn lưu trong database. Đổi cấu hình thành `true` và khởi động lại để cung cấp module mở rộng. Không cần tạo ca để ghi nhật ký hoặc tiếp nhận SOS.

Base URL: `http://localhost:8080/api/v1`. Mọi endpoint cần `Authorization: Bearer <accessToken>`; request có JSON dùng `Content-Type: application/json`. UUID và người thao tác được kiểm tra phía server.

## Chia sẻ cho người thân — API hiện tại

Tên endpoint `caregivers` và vai trò `CAREGIVER` vẫn giữ theo mã. Trong bản gia đình, đây là người thân được chia sẻ hồ sơ, không mặc định là nhân viên chăm sóc.

Chủ hồ sơ thêm tài khoản **đã đăng ký** bằng email. Bản này cấp quyền trực tiếp, chưa có luồng gửi lời mời/chấp nhận qua email. Cấp quyền chỉ áp dụng cho hồ sơ đã chọn.

| Thao tác | Chủ hồ sơ | Người được chia sẻ |
|---|---|---|
| Xem hồ sơ, địa chỉ, liên hệ khẩn cấp và người thân được chia sẻ | Có | Có |
| Sửa/xóa hồ sơ, địa chỉ, liên hệ, quản lý camera | Có | Không |
| Cấp/thu hồi quyền | Có | Không |
| Thêm/xem/sửa/xóa nhật ký | Có | Có, bao gồm bản ghi của thành viên khác |
| Tạo/xem/tiếp nhận SOS | Có | Có |
| Lịch ca/bàn giao — chỉ khi bật phần mở rộng | Xem/quản lý ca; gửi/nhận đúng phân công | Xem lịch; gửi/nhận đúng phân công |
| Xem/đánh dấu thông báo | Chỉ thông báo gửi cho mình | Chỉ thông báo gửi cho mình |

Người chưa được chia sẻ nhận 404 khi truy cập dữ liệu hồ sơ. Khi bật phần mở rộng, người có quyền xem nhưng không phụ trách bàn giao nhận 403 khi gửi/nhận thay người khác. `GET /profiles` trả cả hồ sơ sở hữu và được chia sẻ; response có `ownerAccountId` để frontend xác định vai trò. Thu hồi quyền không xóa nhật ký hay lịch sử người đó đã thực hiện.

| Method | Path | Nội dung |
|---|---|---|
| GET | `/profiles/{profileId}/caregivers` | Nhóm chăm sóc, bao gồm chủ hồ sơ |
| POST | `/profiles/{profileId}/caregivers` | Chủ hồ sơ thêm tài khoản đã đăng ký; trả 201 |
| DELETE | `/profiles/{profileId}/caregivers/{userId}` | Chủ hồ sơ thu hồi quyền; trả 204 |

Body khi thêm:

```json
{"email": "nguoi.cham.soc@example.com"}
```

Response gồm `userId`, `fullName`, `email`, `role` (`OWNER` hoặc `CAREGIVER`). Email được chuẩn hóa chữ thường. Email không tồn tại trả 404; thêm trùng trả 409; thêm chủ hồ sơ làm thành viên trả 400. Trong chế độ gia đình, ca/bàn giao cũ không chặn thu hồi. Chỉ khi bật phần mở rộng, phải xử lý ca chưa kết thúc và bàn giao đang chờ trước khi thu hồi, nếu không trả 409. Thu hồi xóa các thông báo của người đó thuộc hồ sơ và chặn truy cập ở lần gọi API tiếp theo.

Đổi chế độ và thu hồi quyền không xóa dữ liệu ca/bàn giao. Cần rà soát người phụ trách ca cũ khi bật lại phần mở rộng sau khi đã thu hồi quyền trong chế độ gia đình. Quyền xem camera cho người thân chưa có, chỉ chủ tài khoản được quản lý cấu hình camera.

## Quy ước lịch sử

Danh sách nhật ký, SOS, ca và thông báo dùng `page` bắt đầu từ 0 (mặc định 0), `size` từ 1 đến 100 (mặc định 20). Trang vượt dữ liệu trả `items: []` và vẫn giữ tổng số bản ghi.

```json
{"items": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0}
```

Ngày giờ dùng ISO-8601 có múi giờ, ví dụ `2026-10-31T08:00:00+07:00` hoặc `2026-10-31T01:00:00Z`. Response dùng UTC; thời gian lưu với độ chính xác microsecond, phần nhỏ hơn microsecond được bỏ. Khi truyền offset `+07:00` trong query string, URL-encode dấu `+` thành `%2B` hoặc dùng UTC.

## Nhật ký gia đình — API nền tảng hiện có

Yêu cầu đã chốt: tóm tắt sinh hoạt, giấc ngủ và tình trạng hằng ngày; có té ngã/sự cố thì ghi chi tiết. API hiện giữ bản ghi văn bản theo nhóm, có tổng hợp ngày và module sự cố/bằng chứng riêng; chưa tự đo giấc ngủ hoặc tổng hợp từ camera. Có thể ghi một tóm tắt bằng `OTHER` hoặc ghi diễn biến trong `CONDITION`; đây vẫn là văn bản do người dùng nhập, không tự tạo cảnh báo.

| Method | Path | Nội dung |
|---|---|---|
| POST | `/profiles/{profileId}/diary-entries` | Thêm bản ghi; trả 201 và Location |
| GET | `/profiles/{profileId}/diary-entries` | Lịch sử mới nhất trước |
| GET | `/profiles/{profileId}/diary-entries/{entryId}` | Chi tiết |
| PUT | `/profiles/{profileId}/diary-entries/{entryId}` | Thay nội dung bản ghi |
| DELETE | `/profiles/{profileId}/diary-entries/{entryId}` | Xóa bản ghi; trả 204 |

POST/PUT dùng cùng body:

```json
{
  "category": "MEAL",
  "occurredAt": "2026-10-31T01:00:00Z",
  "content": "Ăn sáng được một bát cháo, uống nước đầy đủ."
}
```

`category`: `MEAL` (ăn uống), `SLEEP` (giấc ngủ), `ACTIVITY` (vận động), `CONDITION` (tình trạng), `OTHER` (khác). Bắt buộc đủ ba trường; nội dung không trắng, tối đa 2000 ký tự; `occurredAt` không ở tương lai. Có thể ghi bổ sung một việc đã diễn ra trước đó.

Response gồm `id`, `profileId`, `recordedBy`, `updatedBy`, các trường body và `createdAt`, `updatedAt`. Người tạo/sửa lấy từ token, không nhận từ body. GET lịch sử hỗ trợ `category`, `from`, `to`, `page`, `size`; khoảng thời gian lọc theo `occurredAt`, bao gồm hai đầu. `from > to` trả 400. Thứ tự: `occurredAt`, `createdAt`, `id` giảm dần để phân trang ổn định khi thời điểm bằng nhau.

```http
GET /api/v1/profiles/{profileId}/diary-entries?category=MEAL&from=2026-10-01T00:00:00Z&to=2026-10-31T23:59:59Z&page=0&size=20
```

Lịch sử ở đây là danh sách bản ghi chăm sóc; chưa lưu từng phiên bản trước khi sửa nội dung.

## Yêu cầu hỗ trợ SOS

| Method | Path | Nội dung |
|---|---|---|
| POST | `/profiles/{profileId}/sos-requests` | Chủ động yêu cầu hỗ trợ; trả 201 |
| GET | `/profiles/{profileId}/sos-requests` | Danh sách; lọc tùy chọn `status=OPEN` hoặc `ACKNOWLEDGED` |
| GET | `/profiles/{profileId}/sos-requests/{id}` | Chi tiết |
| POST | `/profiles/{profileId}/sos-requests/{id}/acknowledge` | Xác nhận đã tiếp nhận; trả 200, không có body request |

Body khi tạo:

```json
{"message": "Cần người hỗ trợ tại phòng khách."}
```

Nội dung bắt buộc, không trắng, tối đa 1000 ký tự. Response gồm `id`, `profileId`, `requestedBy`, `message`, `status`, `acknowledgedBy`, `acknowledgedAt`, `createdAt`, `updatedAt`.

Client có thể gửi header `Idempotency-Key` là UUID. Nếu gửi lại cùng khóa, hồ sơ, người gửi và nội dung, API trả lại bản ghi ban đầu và giữ một thông báo. Dùng lại khóa với nội dung khác trả 409. Không cần thêm header cho các client cũ.

Tạo SOS có trạng thái `OPEN` và tạo thông báo `SOS_REQUESTED` cho chủ hồ sơ cùng các thành viên hiện tại, bao gồm người tạo. Chủ hồ sơ hoặc thành viên có thể tiếp nhận; lần đầu chuyển sang `ACKNOWLEDGED`, ghi người/thời gian và gửi `SOS_ACKNOWLEDGED` cho nhóm. Gọi lại giữ nguyên người/thời gian đã tiếp nhận và không tạo thêm thông báo. Thao tác cập nhật và lưu thông báo nằm trong cùng transaction. Tiếp nhận thể hiện người dùng xác nhận qua API, chưa phải trạng thái đã xử lý xong sự cố.

SOS hiện được tạo bởi tài khoản đã đăng nhập có quyền trên hồ sơ; chưa có nút phần cứng, tài khoản thiết bị hoặc cơ chế bấm ẩn danh.

## Phân ca — module cũ, mở rộng bệnh viện/viện dưỡng lão

Các API dưới đây chỉ được đăng ký khi `app.features.institutional-care-enabled=true`; không thuộc luồng bản gia đình mặc định. Dữ liệu cũ được giữ khi tắt module.

| Method | Path | Nội dung |
|---|---|---|
| POST | `/profiles/{profileId}/shifts` | Chủ hồ sơ tạo ca; trả 201 |
| GET | `/profiles/{profileId}/shifts` | Lịch phân trang; ca bắt đầu gần nhất trước |
| GET | `/profiles/{profileId}/shifts/{id}` | Chi tiết ca |
| PUT | `/profiles/{profileId}/shifts/{id}` | Chủ hồ sơ thay thông tin ca |
| DELETE | `/profiles/{profileId}/shifts/{id}` | Chủ hồ sơ xóa ca; trả 204 |

POST/PUT dùng cùng body:

```json
{
  "assigneeId": "<userId-chu-ho-so-hoac-thanh-vien>",
  "startsAt": "2026-10-31T01:00:00Z",
  "endsAt": "2026-10-31T05:00:00Z",
  "notes": "Theo dõi ăn uống và ghi nhật ký trong ca."
}
```

Ba trường đầu bắt buộc; `notes` tùy chọn, tối đa 2000 ký tự. Giờ kết thúc phải sau giờ bắt đầu. Người được phân công phải là chủ hồ sơ hoặc thành viên hiện tại. Mỗi hồ sơ có một người phụ trách trong một khung giờ: ca trùng nhau trả 409; hai ca tiếp giáp được phép. Backend khóa hồ sơ khi thay lịch để tránh hai request tạo ca trùng giờ đồng thời. Bản này chưa kiểm tra một người phụ trách nhiều hồ sơ khác nhau cùng giờ.

Response gồm `id`, `profileId`, `assigneeId`, `startsAt`, `endsAt`, `notes`, `createdAt`, `updatedAt`. Tạo/cập nhật ca tạo thông báo `SHIFT_ASSIGNED` cho người được phân công hiện tại. Ca đã có liên quan đến bàn giao (nguồn hoặc đích) không được sửa/xóa, trả 409 để giữ lịch sử bàn giao.

GET hỗ trợ `assigneeId`, `from`, `to`, `page`, `size`. Khoảng lọc `[from, to)` lấy các ca giao với khoảng đó (`endsAt > from`, `startsAt < to`), khác với lọc thời điểm nhật ký; nếu truyền cả hai, `from` phải trước `to`. Có thể dùng chỉ một đầu. Không tự tạo lịch lặp hoặc ghi nhận chấm công.

## Bàn giao giữa hai ca — module cũ, mở rộng sau

| Method | Path | Nội dung |
|---|---|---|
| POST | `/profiles/{profileId}/shifts/{sourceShiftId}/handover` | Người phụ trách ca nguồn gửi bàn giao; trả 201 |
| GET | `/profiles/{profileId}/shifts/{sourceShiftId}/handover` | Xem bàn giao, bao gồm việc còn chờ |
| POST | `/profiles/{profileId}/shifts/{sourceShiftId}/handover/accept` | Người phụ trách ca đích xác nhận; trả 200 |

Body khi gửi:

```json
{
  "targetShiftId": "<id-ca-nhan-ban-giao>",
  "completedNotes": "Đã hỗ trợ ăn trưa, nghỉ ngơi và cập nhật nhật ký.",
  "pendingNotes": "Ca sau tiếp tục theo dõi giấc ngủ."
}
```

`targetShiftId` bắt buộc; `completedNotes` bắt buộc, không trắng, tối đa 2000 ký tự; `pendingNotes` tùy chọn, tối đa 2000 ký tự. Ca đích phải cùng hồ sơ, khác ca nguồn và bắt đầu từ lúc ca nguồn kết thúc trở đi. Mỗi ca có tối đa một bàn giao đi và một bàn giao đến. Chưa bắt buộc thời điểm gửi/nhận phải trùng thời gian ca.

Response gồm `id`, `profileId`, `sourceShiftId`, `targetShiftId`, `submittedBy`, `completedNotes`, `pendingNotes`, `status` (`SUBMITTED`/`ACCEPTED`), `acceptedBy`, `acceptedAt`, `createdAt`, `updatedAt`. Gửi bàn giao tạo `HANDOVER_SUBMITTED` cho người ca đích; xác nhận tạo `HANDOVER_ACCEPTED` cho người gửi. `resourceId` trong hai loại thông báo này là **sourceShiftId** để mở endpoint bàn giao. Gọi xác nhận nhiều lần giữ nguyên kết quả và chỉ gửi thông báo một lần. Bàn giao đã gửi không được sửa/xóa trong phiên bản này.

## Thông báo trong ứng dụng

| Method | Path | Nội dung |
|---|---|---|
| GET | `/notifications` | Chỉ các thông báo của tài khoản hiện tại; hỗ trợ `unreadOnly=true`, `page`, `size` |
| PUT | `/notifications/{id}/read` | Đánh dấu đã đọc; không có body; gọi lại giữ nguyên `readAt` |

Response bản ghi gồm `id`, `profileId`, `kind`, `resourceId`, `createdAt`, `readAt`. Danh sách mới nhất trước; `readAt: null` nghĩa là chưa đọc. `resourceId` là id SOS cho `SOS_*`, id ca cho `SHIFT_ASSIGNED`, id ca nguồn cho `HANDOVER_*`. Thông báo của tài khoản khác trả 404 khi cố đánh dấu đọc.

Trong chế độ gia đình, danh sách lọc bỏ `SHIFT_ASSIGNED`, `HANDOVER_SUBMITTED`, `HANDOVER_ACCEPTED` ngay tại truy vấn database, trước khi phân trang và tính tổng. Cả danh sách thường và `unreadOnly=true` áp dụng cùng bộ lọc. Dữ liệu thông báo cũ vẫn được lưu. Khi bật phần mở rộng, danh sách trả đủ các loại theo người nhận như trước. Hộp thông báo dùng `resourceId` để mở sự cố, lần nhắc thuốc hoặc lịch hẹn. Cảnh báo AI đã gắn hồ sơ dùng thông báo sự cố hiện có. Xem thêm [luồng trên web](../guides/CARE_WEB.md) và [giám sát AI](../features/AI_MONITORING.md).

Frontend gọi định kỳ `GET /notifications?unreadOnly=true` để hiển thị hộp thông báo và mở tài nguyên tương ứng. Hiện chưa có push notification, WebSocket/SSE, SMS hoặc gọi điện. API và dữ liệu thông báo là phần Backend đã triển khai; ứng dụng đang đóng chưa nhận được thông báo nền.

## Các luồng gia đình mới

Hồ sơ sức khỏe/tài liệu, chỉ số, sự cố, tổng hợp ngày, lịch thuốc/tái khám và scheduler đã có backend. API và quyền chi tiết ở [HEALTH_MODULES.md](../features/HEALTH_MODULES.md). Camera/AI và push tới thiết bị vẫn chưa có.

## Database và kiểm thử

Flyway áp dụng `V2__care_diary.sql` và `V3__care_team_sos_shifts.sql` trên database hiện có; không sửa migration V1 và không cần tạo lại database. Xóa hồ sơ sẽ xóa dữ liệu nhật ký, SOS, ca, bàn giao, chia sẻ và thông báo liên quan. Xóa nhật ký, ca chưa bàn giao hoặc thu hồi thành viên không xóa hồ sơ.

Chạy `mvn test` cho các ca tích hợp gồm CRUD nhật ký, lọc/phân trang, phân quyền, thu hồi quyền, SOS/thông báo, bàn giao và xung đột tạo ca đồng thời. Mặc định dùng H2 ở chế độ PostgreSQL; có thể chạy trên database PostgreSQL **kiểm thử riêng** theo hướng dẫn README.
