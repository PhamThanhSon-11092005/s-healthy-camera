# JSON kiểm thử API S-Healthy

Bộ mẫu được đối chiếu với **108 thao tác HTTP trong 16 controller**: 100 thao tác ở chế độ gia đình, 8 thao tác ca/bàn giao cần bật cấu hình mở rộng. Collection gồm **119 request**, bao gồm các bước bổ sung để đăng ký người thân, thử ba loại chỉ số, chuyển trạng thái sự cố và tạo dữ liệu riêng cho DELETE.

## Các file

- `SHealthy.postman_collection.json`: import vào Postman, có URL, header, query, body, kiểm tra mã HTTP và script lưu token/ID.
- `SHealthy.local.postman_environment.json`: môi trường local, mặc định backend `http://localhost:8080`.
- `request-bodies.json`: các body JSON để tham khảo hoặc sao chép sang Swagger.
- `api-inventory.json`: danh sách method/path, controller, kiểu body và mã HTTP thành công của toàn bộ 108 thao tác.

## Chạy bằng Postman

1. Khởi động backend và database kiểm thử theo [README dự án](../../README.md).
2. Import collection và environment JSON, chọn môi trường **S-Healthy Local Test**. Sửa `baseUrl` nếu đổi cổng; không thêm `/api/v1` vì request đã có prefix này.
3. Chạy các folder từ 01 đến 12 theo thứ tự trong Collection Runner. Có thể chọn toàn collection; các bước camera/ca đang tắt sẽ được bỏ qua. Dùng Postman có hỗ trợ `pm.execution.skipRequest()`.
4. Các request đăng ký đầu tiên tạo email test mới mỗi lượt; đăng nhập tự lưu `ownerToken`, `memberToken`, các request tạo dữ liệu tự lưu ID. Không cần gõ UUID thủ công. Khi gửi từng request, vẫn cần chạy các bước tạo dữ liệu liên quan trước.
5. Folder 15 xóa dữ liệu kiểm thử vừa tạo và đăng xuất. Chạy folder này sau khi hoàn thành các bước cần kiểm tra thủ công. Hai tài khoản test vẫn tồn tại vì backend chưa có API xóa tài khoản.

Các ngày, thời điểm ghi nhận, thời gian hẹn và khung ca được tạo tự động; múi giờ dùng `Asia/Ho_Chi_Minh`. Không dùng `request-bodies.json` như một body duy nhất: hãy lấy riêng object trong `payloads` tương ứng API. Khi dùng Swagger, thay mọi `{{bien}}` bằng giá trị thực. Bearer token là `accessToken` từ đăng nhập.

Collection chỉ gọi các endpoint ứng dụng trong controller; `/v3/api-docs` và Swagger UI là công cụ tài liệu của framework. Các request GET, DELETE và thao tác không khai báo `@RequestBody` không gửi body JSON.

## Các bước có điều kiện

### Tài liệu và bằng chứng sự cố

Đặt `medicalFilePath` thành đường dẫn tuyệt đối của một PDF/PNG/JPG/JPEG hợp lệ, tối đa 10 MB, hoặc chọn file ở tab **Body → form-data → file** của request upload. Khi chọn file trực tiếp, vẫn đặt `medicalFilePath` khác rỗng để qua điều kiện bỏ qua request. Cho phép Postman đọc file trong working directory hoặc cấp quyền truy cập file tương ứng.

Upload dùng **multipart/form-data**, không thể thay bằng JSON. Không tự đặt header Content-Type; Postman tạo boundary. Query `historyId` có sẵn nhưng đang tắt; bật nếu muốn gắn tài liệu vào tiền sử vừa tạo. Upload thành công lưu `documentId`, được dùng cho tải file và đính kèm bằng chứng. Nếu không cấu hình file, upload và các request cần `documentId` được bỏ qua; các API liệt kê tài liệu vẫn chạy.

### Xác nhận uống thuốc

Bước đăng ký đầu tiên đặt giờ nhắc cách hiện tại khoảng 2 phút. Backend chỉ sinh `intakeId` khi giờ nhắc đến hạn và scheduler chạy (mặc định mỗi 30 giây). Nếu muốn kiểm thử xác nhận, giữ lại dữ liệu trước folder 15, chờ giờ nhắc và scheduler, rồi gửi lại GET `/medication-intakes` và PUT `/medication-intakes/{id}/confirmation`. Kiểm tra scheduler được bật; nếu đã qua giờ trước khi tạo lịch, sửa `times` thành một giờ tương lai rồi cập nhật lịch.

GET lịch sử tự lấy ID PENDING của đúng lịch nhắc vừa tạo. Nếu chưa có `intakeId`, bước xác nhận được bỏ qua. TAKEN, SKIPPED, NOT_TAKEN là ba lựa chọn; dùng lần nhắc PENDING khác nhau để thử từng lựa chọn vì API không cho ghi đè kết quả đã xác nhận. `PENDING` không phải giá trị xác nhận hợp lệ.

### Camera và HLS

Đặt `enableCamera=true`, cấu hình `cameraRtspUrl`, `cameraUsername`, `cameraPassword`, MediaMTX và allowlist IP/port theo [CAMERA_STREAMING.md](../guides/CAMERA_STREAMING.md). URL RTSP mẫu cần thay bằng địa chỉ/đường dẫn đúng của camera; thông tin đăng nhập để ở các trường riêng.

Luồng request tạo/sửa camera → kiểm tra kết nối → cấp quyền CAMERA_VIEW cho người thân → tạo phiên → đọc playlist. Phiên tự lưu `streamSessionId`, `streamToken`; request HLS gửi cả Bearer và `X-Stream-Token`. `hlsFile=index.m3u8` mặc định; thay bằng tên playlist con/segment lấy từ nội dung playlist để kiểm tra file khác qua cùng endpoint. TTL phiên mặc định 5 phút. Dừng phiên và thu hồi quyền ở folder 15.

Collection kiểm tra mã HTTP thành công. API check-connection có thể trả HTTP 200 với `state=OFFLINE` hoặc `ERROR`; cần đọc `state` để đánh giá kết nối. Thành công của CRUD hoặc tạo phiên không xác nhận video đang hoạt động. Hai request demo trả HTML/JavaScript, request HLS trả playlist/segment chứ không phải JSON. Có thể đổi Bearer của request xem sang `{{memberToken}}` để thử thành viên sau khi được cấp quyền.

### Ca và bàn giao

Backend mặc định không đăng ký 8 API này. Bật `app.features.institutional-care-enabled=true` và khởi động lại, sau đó đặt `enableInstitutionalCare=true` trong environment Postman. Hai cờ ở server và Postman có mục đích riêng, cần bật cả hai.

Bộ mẫu tạo ca nguồn và ca đích liên tiếp cho chủ hồ sơ để gửi/nhận bàn giao bằng `ownerToken`. Tạo một ca riêng chưa bàn giao để kiểm tra DELETE; ca đã liên quan đến bàn giao không thể sửa/xóa riêng. Nếu đổi người được phân công, đổi Bearer của bước gửi/nhận tương ứng. Xóa hồ sơ ở folder 15 dọn cả các ca còn lại.

## Các ràng buộc dễ gặp

- Sự cố: OPEN → ACKNOWLEDGED → IN_PROGRESS → RESOLVED → CLOSED. RESOLVED cần `result`. Collection dùng một sự cố OPEN riêng để kiểm tra DELETE.
- Lịch khám: mẫu dùng CANCELLED để chạy ngay được. Muốn thử COMPLETED, phải đợi đến giờ hẹn; không thể chuyển từ CANCELLED sang COMPLETED. DELETE lịch khám là hủy lịch, có thể gọi lại sau CANCELLED.
- Chỉ số: BLOOD_PRESSURE dùng `mmHg` và hai giá trị; HEART_RATE dùng `bpm`; TEMPERATURE dùng `C`. Các body mẫu là dữ liệu giả lập.
- Các bộ lọc tùy chọn nằm trong tab Params và đang tắt. Bật khi cần; `page` bắt đầu từ 0, `size` từ 1 đến 100. Ngày dùng `YYYY-MM-DD`, thời điểm dùng ISO-8601, ví dụ hậu tố `Z`.
- Folder dọn dữ liệu chỉ an toàn khi các biến ID vẫn trỏ tới dữ liệu do lượt kiểm thử tạo. Nếu thay ID bằng dữ liệu khác, các thao tác DELETE sẽ tác động đến dữ liệu đó.

JSON, cấu trúc request và độ bao phủ endpoint được kiểm tra tĩnh. Bộ file này chưa được chạy trực tiếp với backend/Postman trong lần tạo này; request bị bỏ qua do thiếu điều kiện không được tính là đã kiểm thử thành công.
