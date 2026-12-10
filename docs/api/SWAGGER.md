> **Cập nhật Camera Streaming 13/11/2026:** Đã bổ sung HLS qua MediaMTX, quyền CAMERA_VIEW, phiên xem ngắn hạn, API trạng thái và demo có xác thực. Xem [triển khai camera hiện tại](../guides/CAMERA_STREAMING.md) và báo cáo kiểm thử đi kèm. Các mô tả camera chỉ có CRUD bên dưới phản ánh giai đoạn trước cập nhật này. Chưa có WebRTC/AI, chưa xác nhận camera vật lý.

Thử streaming: Authorize → tạo camera bằng tài khoản owner → nhóm **Camera streaming**, POST check-connection → GET status → cấp viewer nếu cần → POST stream-sessions. Swagger có thể thử GET playlist bằng X-Stream-Token nhưng không phải trình phát video; chạy scripts/serve-camera-demo.ps1 và mở http://localhost:5173 để xem/dừng. Không dán RTSP credentials vào đường dẫn phát. Kết quả kiểm thử 60/60 H2 và 60/60 PostgreSQL, nguồn giả lập và giới hạn ở CAMERA_STREAMING_REPORT.md.

# Test API hiện có cho bản gia đình bằng Swagger UI

> **Cập nhật bốn module:** đã có hồ sơ sức khỏe/tệp bệnh án, chỉ số, tổng hợp nhật ký, sự cố, nhắc thuốc và tái khám. API hiện hành và quy tắc chi tiết: [HEALTH_MODULES.md](../features/HEALTH_MODULES.md); bằng chứng kiểm thử: [IMPLEMENTATION_REPORT.md](../reports/IMPLEMENTATION_REPORT.md). Camera HLS có API/demo riêng; AI, frontend sản phẩm và push thiết bị chưa có.


Định hướng hiện tại là [gia đình theo dõi người thân lớn tuổi](../features/FAMILY_SCOPE.md). Hướng dẫn này kiểm tra backend hiện có; video HLS có demo riêng trong CAMERA_STREAMING.md. AI và push thiết bị vẫn cần xây.

Backend tích hợp `springdoc-openapi-starter-webmvc-ui` 3.2.0, tương thích với Spring Boot 4. Swagger UI hiển thị các API hiện có theo nhóm tiếng Việt và hỗ trợ gửi Bearer token bằng nút **Authorize**. Tài liệu JSON chỉ mô tả các đường dẫn `/api/v1/**`.

## 1. Khởi động và mở Swagger

Sau khi IntelliJ tải lại Maven và Backend khởi động thành công, mở:

- Giao diện: http://localhost:8080/swagger-ui.html
- OpenAPI JSON: http://localhost:8080/v3/api-docs

Nếu dùng cổng khác, thay `8080` bằng cổng Backend đang chạy. Khi chạy trong IntelliJ, tiếp tục nạp file `.env`; nếu Windows có `SERVER_SSL_ENABLED=true` nhưng chưa cấu hình HTTPS, giữ Program arguments `--server.ssl.enabled=false` cho lần chạy HTTP cục bộ.

Trang Swagger và tài liệu được phép đọc khi chưa đăng nhập. Các API nghiệp vụ vẫn yêu cầu token. Swagger gửi request vào database Backend đang kết nối; các thao tác tạo, sửa và xóa có hiệu lực thực tế.

## 2. Đăng ký, đăng nhập và Authorize

1. Mở nhóm **Tài khoản** → `POST /api/v1/auth/register` → **Try it out**.
2. Điền body và chọn **Execute**. Đăng ký thành công trả HTTP 201; nếu tài khoản đã có, chuyển sang đăng nhập.

```json
{
  "fullName": "Người dùng thử",
  "email": "swagger.demo@example.com",
  "password": "DemoPassword123!"
}
```

3. Chọn `POST /api/v1/auth/login`, nhập email/mật khẩu vừa đăng ký và **Execute**.

```json
{
  "email": "swagger.demo@example.com",
  "password": "DemoPassword123!"
}
```

4. Sao chép giá trị `accessToken` từ **Response body**.
5. Bấm **Authorize** ở đầu trang → dán token vào ô `bearerAuth` → **Authorize** → **Close**. Chỉ dán token, không thêm `Bearer ` vì Swagger tự thêm tiền tố.
6. Thử `GET /api/v1/auth/me`; kết quả HTTP 200 và thông tin tài khoản cho biết token đang dùng được.

Token của dự án là chuỗi opaque, không phải JWT. Phiên mặc định hết hạn sau 12 giờ. Sau khi gọi đăng xuất hoặc token hết hạn, đăng nhập lại và cập nhật token trong **Authorize**. Nút Logout trong cửa sổ Authorize chỉ bỏ token khỏi Swagger; để thu hồi phiên trên Backend, gọi `POST /api/v1/auth/logout`.

## 3. Test theo luồng gia đình hiện có

1. **Hồ sơ, địa chỉ và liên hệ**: tạo hồ sơ, lấy `id` trong response làm `profileId`; thêm địa chỉ và liên hệ cho hồ sơ.
2. **Chia sẻ cho người thân**: đăng ký tài khoản thứ hai, dùng chủ hồ sơ thêm người đó bằng email qua endpoint `caregivers`; đổi token để kiểm tra hồ sơ được chia sẻ.
3. **Nhật ký gia đình**: nhập tóm tắt sinh hoạt/giấc ngủ/tình trạng, dùng `OTHER`, `SLEEP` hoặc `CONDITION` và thời điểm đã diễn ra; kiểm tra đọc/lọc/sửa. Daily-summary tổng hợp bản ghi theo ngày; nhóm Sự cố gia đình có quy trình riêng.
4. **SOS thủ công**: tạo SOS, đổi sang token người thân để xem thông báo và gọi acknowledge. Kiểm tra phân biệt đánh dấu đọc với tiếp nhận SOS.
5. **Cấu hình camera**: dùng chủ hồ sơ khai báo RTSP; tiếp tục check-connection, cấp CAMERA_VIEW và tạo stream-session trong nhóm Camera streaming. Xem video bằng demo, chưa phát hiện AI. Người thân được chia sẻ hiện chưa được quản lý camera.
6. **Đăng nhập lại và quyền**: kiểm tra dữ liệu còn sau đăng xuất/đăng nhập; thu hồi quyền người thân rồi xác nhận mất quyền truy cập. Chế độ gia đình không chặn thu hồi vì ca/bàn giao cũ.

Khi thử nhiều tài khoản, **Authorize** bằng token đúng với người đang thao tác; có thể dùng hai cửa sổ trình duyệt riêng. Chủ hồ sơ có quyền chia sẻ. Có thể chạy cùng luồng bằng [family-workflows.http](http/family-workflows.http), không cần tạo ca hoặc bàn giao.

### Kiểm tra module cũ dành cho mở rộng sau — tùy chọn

Mặc định `app.features.institutional-care-enabled=false`: Swagger không hiển thị nhóm phân ca/bàn giao và API tương ứng cũng không được đăng ký. Muốn kiểm tra module mở rộng, đổi cấu hình thành `true` trong `application.properties`, khởi động lại backend rồi tải lại Swagger. Sau đó dùng [care-workflows.http](http/care-workflows.http), bước 17–23, cùng quy tắc trong [CARE_WORKFLOWS.md](CARE_WORKFLOWS.md). Nó không phải điều kiện hoàn thành demo gia đình.

Nhóm hiện tại có tên “Chia sẻ cho người thân” và “Nhật ký gia đình”. Endpoint `/caregivers`, các enum/role và định dạng request cũ được giữ.

### Phần mục tiêu chưa thể thử bằng Swagger hiện tại

Video HLS đã có demo; AI và push thiết bị chưa có. Bốn module mới có các nhóm Swagger Hồ sơ sức khỏe, Tài liệu bệnh án, Chỉ số sức khỏe, Sự cố gia đình, Nhắc uống thuốc và Tái khám. Payload/quyền tại HEALTH_MODULES.md. Upload dùng multipart file, không dùng JSON base64. Scheduler sinh thông báo database, không chứng minh thiết bị đã nhận push.

## 4. Đọc kết quả và xử lý lỗi

| HTTP | Ý nghĩa thường gặp |
|---|---|
| 200 / 201 | Đọc, cập nhật hoặc tạo thành công |
| 204 | Xóa hoặc đăng xuất thành công, response không có body |
| 400 | Kiểm tra JSON, enum, UUID, thời gian và dữ liệu bắt buộc |
| 401 | Chưa Authorize, token sai, hết hạn hoặc đã đăng xuất |
| 403 | Người dùng không được phép thực hiện thao tác, chẳng hạn nhận bàn giao thay người khác |
| 404 | Sai id hoặc tài nguyên không thuộc hồ sơ được phép truy cập |
| 409 | Email trùng, ca trùng giờ hoặc vi phạm điều kiện nghiệp vụ |

Nếu Swagger không mở được sau khi thêm thư viện, tải lại Maven, khởi động lại Backend và kiểm tra đúng cổng. Nếu API trả 401, kiểm tra token trong Authorize trước khi gửi lại request.

Tài liệu tham chiếu: [phạm vi gia đình](../features/FAMILY_SCOPE.md), [API nền tảng](API.md), [API gia đình và module cũ](CARE_WORKFLOWS.md), [springdoc Getting Started](https://springdoc.org/getting-started.html).
