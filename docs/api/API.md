> **Cập nhật Camera Streaming 13/11/2026:** Đã bổ sung HLS qua MediaMTX, quyền CAMERA_VIEW, phiên xem ngắn hạn, API trạng thái và demo có xác thực. Xem [triển khai camera hiện tại](../guides/CAMERA_STREAMING.md) và báo cáo kiểm thử đi kèm. Các mô tả camera chỉ có CRUD bên dưới phản ánh giai đoạn trước cập nhật này. Chưa có WebRTC/AI, chưa xác nhận camera vật lý.

Camera streaming: POST `/api/v1/cameras/{id}/stream-sessions` không cần body, trả 201 `{id,streamToken,expiresAt,playlist}`. Dùng Bearer và `X-Stream-Token` khi GET playlist/segment. DELETE `/api/v1/cameras/{id}/stream-sessions/{sessionId}` kết thúc phiên. Owner cấp/thu hồi CAMERA_VIEW bằng PUT/DELETE `/api/v1/cameras/{id}/viewers/{userId}` sau khi chia sẻ hồ sơ. GET `/api/v1/cameras/viewable` liệt kê camera được xem; POST `/{id}/check-connection`, GET `/{id}/status` kiểm tra/xem trạng thái. Danh sách đầy đủ và mã lỗi ở CAMERA_STREAMING.md.

# API S-Healthy v1

> **Cập nhật bốn module:** đã có hồ sơ sức khỏe/tệp bệnh án, chỉ số, tổng hợp nhật ký, sự cố, nhắc thuốc và tái khám. API hiện hành và quy tắc chi tiết: [HEALTH_MODULES.md](../features/HEALTH_MODULES.md); bằng chứng kiểm thử: [IMPLEMENTATION_REPORT.md](../reports/IMPLEMENTATION_REPORT.md). Camera HLS có API/demo riêng; AI, frontend sản phẩm và push thiết bị chưa có.


## Phạm vi và trạng thái

Định hướng sản phẩm hiện tại là **gia đình theo dõi sức khỏe người thân lớn tuổi**, theo [FAMILY_SCOPE.md](../features/FAMILY_SCOPE.md). Tài liệu này mô tả API **đã có trong mã**, không phải toàn bộ API mục tiêu của bản gia đình.

API mới cho bệnh án/tài liệu, chỉ số, sự cố, tổng hợp ngày và lịch nhắc nằm trong HEALTH_MODULES.md. `medicalNotes` vẫn chỉ là ghi chú văn bản của hồ sơ cũ; dữ liệu mới dùng endpoint riêng. Video HLS có API theo ../guides/CAMERA_STREAMING.md; AI và push thiết bị chưa có API.

Phân ca/bàn giao thuộc giai đoạn bệnh viện/viện dưỡng lão sau bản gia đình. Mặc định `app.features.institutional-care-enabled=false`: không đăng ký API này, không hiển thị trong Swagger, request đã xác thực trả 404. Bật cấu hình thành `true` và khởi động lại để dùng phần mở rộng. Bản gia đình giữ nhật ký đơn giản hiện có và còn cần bổ sung tổng hợp ngày/chi tiết sự cố.

## Quy ước API hiện tại

Base URL: `http://localhost:8080/api/v1`. JSON UTF-8. Mã tài nguyên là UUID; ngày sinh `yyyy-MM-dd`; timestamp ISO-8601 UTC. Các ví dụ chỉ là dữ liệu minh họa.

Ngoại trừ đăng ký và đăng nhập, mọi API cần:

```http
Authorization: Bearer <accessToken>
Content-Type: application/json
```

`Content-Type` cần khi có JSON body. Token là chuỗi opaque, client lưu và gửi nguyên chuỗi, không giải mã như JWT. Token hết hạn sau 12 giờ; khi nhận 401, đăng nhập lại. Đăng xuất thu hồi phiên hiện tại; các phiên trên thiết bị khác vẫn tồn tại. Không gửi token qua query string. Dùng HTTPS khi triển khai ngoài máy phát triển.

## Danh sách endpoint

| Method | Path sau `/api/v1` | Chức năng | Thành công |
|---|---|---|---|
| POST | `/auth/register` | Đăng ký tài khoản | 201 |
| POST | `/auth/login` | Đăng nhập | 200 |
| GET | `/auth/me` | Tài khoản hiện tại | 200 |
| POST | `/auth/logout` | Thu hồi token hiện tại | 204 |
| POST | `/profiles` | Tạo hồ sơ | 201 |
| GET | `/profiles` | Danh sách hồ sơ của mình | 200 |
| GET | `/profiles/{profileId}` | Chi tiết hồ sơ | 200 |
| PUT | `/profiles/{profileId}` | Thay thông tin hồ sơ | 200 |
| DELETE | `/profiles/{profileId}` | Xóa hồ sơ và cấu hình trực thuộc | 204 |
| PUT | `/profiles/{profileId}/address` | Tạo/thay địa chỉ giám sát | 200 |
| GET | `/profiles/{profileId}/address` | Đọc địa chỉ | 200 |
| DELETE | `/profiles/{profileId}/address` | Xóa địa chỉ nếu có | 204 |
| POST | `/profiles/{profileId}/emergency-contacts` | Thêm liên hệ | 201 |
| GET | `/profiles/{profileId}/emergency-contacts` | Danh sách liên hệ theo priority tăng dần | 200 |
| GET | `/profiles/{profileId}/emergency-contacts/{contactId}` | Chi tiết liên hệ | 200 |
| PUT | `/profiles/{profileId}/emergency-contacts/{contactId}` | Thay thông tin liên hệ | 200 |
| DELETE | `/profiles/{profileId}/emergency-contacts/{contactId}` | Xóa liên hệ | 204 |
| POST | `/cameras` | Khai báo camera cho tài khoản hiện tại | 201 |
| GET | `/cameras` | Danh sách camera của mình | 200 |
| GET | `/cameras?profileId={profileId}` | Lọc camera theo hồ sơ của mình | 200 |
| GET | `/cameras/{cameraId}` | Chi tiết cấu hình công khai của camera | 200 |
| PUT | `/cameras/{cameraId}` | Thay toàn bộ cấu hình camera | 200 |
| DELETE | `/cameras/{cameraId}` | Xóa cấu hình camera | 204 |

Các endpoint hồ sơ, địa chỉ, liên hệ và camera trong bảng trên giữ định dạng cũ; GET danh sách trả về mảng `[]` khi chưa có dữ liệu. `GET /profiles` bao gồm hồ sơ sở hữu và được chia sẻ. Các API PUT thay thế thông tin theo body đầy đủ, không phải PATCH. Địa chỉ, liên hệ, camera được tải qua endpoint riêng, không lồng trong response hồ sơ.

API chia sẻ người thân, nhật ký gia đình, SOS và thông báo được mô tả trong [Luồng gia đình và phần mở rộng hiện có](CARE_WORKFLOWS.md), kèm [request mẫu hai người thân](http/family-workflows.http) không cần phân ca/bàn giao. Request cũ có ca/bàn giao được giữ tại [care-workflows.http](http/care-workflows.http) để tham chiếu cho bản mở rộng. Danh sách nhật ký/SOS/ca/thông báo có phân trang, trả `{items, page, size, totalElements, totalPages}`.

## 1. Đăng ký và đăng nhập

`POST /auth/register`:

```json
{
  "fullName": "Phạm Thanh Sơn",
  "email": "son@example.com",
  "password": "DemoPassword123!"
}
```

Trả về `id`, `email`, `fullName`; không tự đăng nhập. Email được chuẩn hóa chữ thường và là duy nhất. Mật khẩu tối thiểu 8 ký tự, tối đa 72 byte UTF-8 do giới hạn BCrypt; không tự cắt mật khẩu. Tên tối đa 120 ký tự, email tối đa 254.

`POST /auth/login`:

```json
{
  "email": "son@example.com",
  "password": "DemoPassword123!"
}
```

Response:

```json
{
  "accessToken": "<token-ngau-nhien>",
  "tokenType": "Bearer",
  "expiresAt": "2026-10-30T18:00:00Z",
  "user": {
    "id": "<userId>",
    "email": "son@example.com",
    "fullName": "Phạm Thanh Sơn"
  }
}
```

Lưu `accessToken` để gọi các bước tiếp theo. `POST /auth/logout` không có body, trả 204; token đó sau đó nhận 401. Đăng nhập lại để nhận token mới.

## 2. Tạo hồ sơ

`POST /profiles`; body tương tự khi `PUT /profiles/{profileId}`:

```json
{
  "fullName": "Nguyễn Văn A",
  "dateOfBirth": "1955-06-15",
  "ageGroup": "ELDERLY",
  "gender": "MALE",
  "medicalNotes": "Thông tin do gia đình khai báo"
}
```

Response gồm `id`, `ownerAccountId`, các trường trên và `createdAt`, `updatedAt`. Lưu `id` làm `profileId`. Không gửi `ownerId`: server lấy tài khoản từ token. So sánh `ownerAccountId` với tài khoản hiện tại để hiển thị thao tác của chủ hồ sơ. `ageGroup`: `ELDERLY`, `CHILD`, `ADULT`; bản gia đình tập trung `ELDERLY`, các enum cũ chưa bị sửa. `gender`: `MALE`, `FEMALE`, `OTHER`, `UNSPECIFIED`. Ngày sinh không ở tương lai. `medicalNotes` tùy chọn, tối đa 2000 ký tự; đây là ghi chú người dùng nhập. Nhóm tuổi do người dùng khai báo, chưa tự kiểm tra khớp khoảng tuổi trong thiết kế.

Người được chủ hồ sơ chia sẻ có thể GET hồ sơ, địa chỉ và liên hệ khẩn cấp. Chỉ chủ hồ sơ được sửa/xóa các dữ liệu này hoặc quản lý camera; người chưa được chia sẻ nhận 404.

## 3. Địa chỉ giám sát

`PUT /profiles/{profileId}/address`:

```json
{
  "addressLine": "12 Đường A, tầng 2, phòng khách",
  "ward": "Phường A",
  "province": "TP Hồ Chí Minh",
  "countryCode": "VN",
  "latitude": 10.762622,
  "longitude": 106.660172
}
```

Response gồm `id`, `profileId` và các trường trên. Mỗi hồ sơ có một địa chỉ; gọi PUT tiếp để cập nhật. Địa chỉ là nơi người được chăm sóc ở, không tự lấy vị trí điện thoại người chăm sóc. `addressLine` tối đa 300; `ward`, `province` tối đa 120; `countryCode` đúng hai chữ cái. Tọa độ tùy chọn nhưng phải có cả hai hoặc không có cả hai; latitude từ -90 đến 90, longitude từ -180 đến 180. Chưa xác minh địa chỉ hay geocoding.

## 4. Liên hệ khẩn cấp

`POST /profiles/{profileId}/emergency-contacts`; PUT dùng cùng body:

```json
{
  "fullName": "Nguyễn Thị B",
  "phone": "+84901234567",
  "relationship": "Con gái",
  "priority": 1
}
```

Response gồm `id`, `profileId` và các trường trên. `priority` từ 1 đến 100, số nhỏ xếp trước; cùng priority thì xếp theo thời điểm tạo. Phone chỉ kiểm tra định dạng cơ bản, không xác minh thuê bao hoặc khả năng nhận cuộc gọi. Tên tối đa 120 ký tự, quan hệ tối đa 80. Chưa gửi SMS hoặc gọi điện.

## 5. Khai báo camera

`POST /cameras`:

```json
{
  "profileId": "<profileId>",
  "name": "Camera phòng khách",
  "streamUrl": "rtsp://192.168.1.50:554/stream1",
  "username": "tai_khoan_camera",
  "password": "mat_khau_camera",
  "enabled": true
}
```

Tên tài khoản/mật khẩu camera là thông tin thiết bị, khác tài khoản S-Healthy. `profileId` phải thuộc tài khoản hiện tại. `ownerAccountId` luôn được xác định từ token, không từ body. URL chỉ chấp nhận RTSP/RTSPS có host hợp lệ, không nhúng user/password trong URL. Body `username` và `password` cần cùng có giá trị hoặc cùng bỏ trống nếu nguồn thử không yêu cầu xác thực. URL tối đa 2048 ký tự; username tối đa 128; password tối đa 256; tên tối đa 120.

Response:

```json
{
  "id": "<cameraId>",
  "ownerAccountId": "<userId>",
  "profileId": "<profileId>",
  "name": "Camera phòng khách",
  "sourceType": "RTSP",
  "credentialsConfigured": true,
  "enabled": true,
  "status": "NOT_CONNECTED",
  "createdAt": "2026-10-30T06:00:00Z",
  "updatedAt": "2026-10-30T06:00:00Z"
}
```

Response không chứa nguồn RTSP, username, password hoặc ciphertext. GET cũng không trả các thông tin này. Nguồn và thông tin đăng nhập được mã hóa trong database.

`PUT /cameras/{cameraId}` dùng body đầy đủ như POST: cần gửi lại nguồn và thông tin đăng nhập; nếu bỏ cả username/password, cấu hình xác thực cũ bị xóa. Đổi cấu hình sẽ đưa camera về `NOT_CONNECTED` nếu bật, hoặc `DISABLED` nếu tắt. Camera có thể chuyển sang hồ sơ khác của cùng tài khoản.

201 của CRUD chỉ có nghĩa đã lưu cấu hình. Dùng POST /cameras/{id}/check-connection để kiểm tra nguồn đã lưu; POST /cameras/{id}/stream-sessions để cấp phiên HLS. Chi tiết: [Giải pháp camera](../features/CAMERA.md).

## Mã lỗi

| HTTP | Ý nghĩa |
|---|---|
| 400 | JSON, UUID, enum, dữ liệu hoặc cấu hình nguồn camera không hợp lệ |
| 401 | Chưa đăng nhập, sai mật khẩu, token hết hạn/đã thu hồi/không hợp lệ |
| 403 | CORS origin không được phép hoặc truy cập bị từ chối |
| 404 | Tài nguyên không tồn tại hoặc thuộc tài khoản khác |
| 409 | Email trùng hoặc xung đột ràng buộc dữ liệu |

Lỗi nghiệp vụ trả `application/problem+json`, ví dụ:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Dữ liệu không hợp lệ.",
  "instance": "/api/v1/profiles",
  "errors": {
    "fullName": "must not be blank"
  }
}
```

Không dựa vào nội dung câu chữ để xử lý lỗi; client dựa trên status và `errors` nếu có. Lỗi CORS do filter có thể không theo cấu trúc Problem Details.
