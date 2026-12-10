# Camera streaming — triển khai ngày 13/11/2026

Camera gia đình trên website hiện thuộc tài khoản quản lý. Quy trình thêm camera, cấp quyền bằng email và đăng ký nhận diện nằm trong [hướng dẫn frontend](../../frontend/README.md#camera-gia-đình-và-nhận-diện-người-thân). Các ví dụ có `profileId` dưới đây mô tả API tương thích cho camera theo hồ sơ.

## Kiến trúc thực tế

Camera RTSP/RTSPS → MediaMTX 1.15.4 → WebRTC hoặc HLS cho trình duyệt, RTSP nội bộ cho worker Windows native.

Màn hình **Camera trực tiếp** ưu tiên WebRTC để giảm trễ. Nếu trình duyệt hoặc nguồn chưa kết nối được WebRTC, trình phát chuyển sang HLS. Trình xem WebRTC nhận video H.264. HLS hỗ trợ AAC từ nguồn tương thích và là đường dự phòng cho worker nền. Nhận diện khuôn mặt và điểm cơ thể xử lý khung hình đang phát trong trình duyệt. Điểm cơ thể dùng Pose Landmarker Lite do backend cấp cho phiên xem. Luồng streaming không ghi hình.

Opaque Bearer token tiếp tục dùng header Authorization, không đổi JWT, không đặt token đăng nhập trên URL. Mỗi phiên có token ngẫu nhiên riêng, chỉ lưu SHA-256 trong database, gửi bằng X-Stream-Token. Mọi playlist và segment đều yêu cầu cả hai header, phiên đúng người/camera, còn hạn, camera bật và còn quyền. Browser không nhận RTSP URL, camera credentials hoặc internal streaming password. Playlist chỉ chấp nhận tham chiếu file tương đối, không chuyển tiếp URL/query do upstream tùy ý cung cấp.

MediaMTX API, HLS và signaling WebRTC dùng Basic authentication nội bộ. Browser gửi đề nghị WebRTC qua Spring Boot bằng Bearer token và token phiên xem. Backend đóng phiên WebRTC khi hết hạn, đăng xuất hoặc mất quyền. Mặc định Windows native và Docker dành cho trình duyệt trên cùng máy, với signaling loopback cổng 8889 và luồng mã hóa qua UDP 8189. RTSP native lắng nghe TCP trên loopback với tài khoản chỉ đọc. Bản cấu hình Docker giữ RTSP ở trạng thái tắt. RTMP, SRT và playback của MediaMTX bị tắt. Khởi động lại backend và MediaMTX sau khi cập nhật.

## Local Windows

Trong thư mục pom.xml, cần JDK 21, PostgreSQL và Docker Desktop (Docker CLI phải trong PATH):

```powershell
.\scripts\initialize-local-env.ps1
.\scripts\initialize-streaming-env.ps1
```

Script thứ hai chỉ thêm STREAMING_INTERNAL_PASSWORD ngẫu nhiên nếu thiếu; giữ nguyên secret cũ. Secret sinh bằng hex, không in ra terminal. Nếu tự cấu hình, dùng chuỗi hex ít nhất 32 byte để tránh ký tự phá JSON trong Compose.

Thêm IP **đúng của thiết bị camera**, không phải IP máy chủ backend, vào .env:

```dotenv
CAMERA_ALLOWED_IPS=192.168.10.15
CAMERA_ALLOWED_PORTS=554,8322
```

Đây là địa chỉ minh họa, không phải camera đã được kiểm chứng. Nhiều IP cách nhau dấu phẩy, không có khoảng trắng. Chính sách chỉ nhận IPv4 literal trong allowlist, không DNS, không tự mở toàn LAN. Chặn loopback, link-local/metadata, multicast, unspecified và CGNAT. Không cho phép IP database/hạ tầng quản trị trong allowlist. Camera là thiết bị tin cậy; triển khai Internet còn cần firewall egress của MediaMTX chỉ tới các camera được cấp phép, để hạn chế cả redirect từ nguồn RTSP. Backend không thể áp firewall mạng cho Docker host từ mã Java.

```powershell
docker compose -f compose.yaml -f compose.camera.yaml --profile camera up -d mediamtx
.\scripts\start-backend.ps1
```

Nếu Docker Desktop chưa chạy, có thể dùng MediaMTX Windows 1.15.4 với cùng cấu hình và secret. Chạy trình khởi động native và backend ở hai terminal riêng:

```powershell
.\scripts\start-mediamtx-native.ps1
.\scripts\start-backend.ps1
```

Trình khởi động native mặc định tìm `target/camera-tools/mediamtx/mediamtx.exe`. Dùng `-Executable` để chỉ định vị trí khác. Chọn một cách chạy MediaMTX vì cả hai đều dùng các cổng local 9997 và 8888. Với cách native, nhấn Ctrl+C trong terminal MediaMTX để dừng.

PostgreSQL cũ không bị sửa hoặc restart bởi lệnh chỉ khởi động mediamtx. Dừng riêng dịch vụ video:

```powershell
docker compose -f compose.yaml -f compose.camera.yaml --profile camera stop mediamtx
```

Không chạy down -v, clean hoặc xóa target. Overlay riêng giúp lệnh Compose database cũ không cần secret streaming.

## Khai báo camera thật và xem video

1. Đăng nhập qua Swagger, Authorize opaque accessToken như trước.
2. POST /api/v1/cameras với profileId thuộc chủ tài khoản, name, streamUrl RTSP/RTSPS không nhúng credentials, username/password riêng và enabled=true. Dùng đường dẫn RTSP đúng từ nhà sản xuất; không giả định mọi camera cùng đường dẫn.
3. POST /api/v1/cameras/{id}/check-connection. Đây là đọc playlist thật qua MediaMTX, không chỉ thử TCP/cú pháp URL. Nguồn phải gửi frame và codec được HLS hỗ trợ. ONLINE chỉ có nghĩa đã nhận playlist trong lần kiểm tra gần nhất.
4. Mở terminal khác, chạy `.\scripts\serve-camera-demo.ps1`, rồi mở http://localhost:5173 trên Chrome/Edge. CORS mặc định đã cho phép origin này. Không mở trực tiếp file bằng file://.
5. Đăng nhập tài khoản S-Healthy; danh sách chỉ hiện camera được phép xem. Chọn camera, bấm Xem trực tiếp. Dừng để kết thúc phiên. Đăng xuất thu hồi phiên tài khoản. Token chỉ giữ trong bộ nhớ tab; không localStorage, cookie hoặc URL.

Trang launcher dùng Java 21 để phục vụ form đăng nhập tại loopback cổng 5173. HTML trình xem và thư viện hls.js được tải từ API sau khi đăng nhập. GET trực tiếp /api/v1/camera-demo thiếu Bearer trả 401.

Samsung A21 chạy ứng dụng IP Camera đã phát thành công qua website thử nghiệm ngày 19/11/2026. Xem [kết quả kiểm thử và kế hoạch giám sát](../features/CORE_MONITORING.md).

Với camera gia đình, tạo camera bằng cách bỏ `profileId`, rồi cấp quyền bằng email qua `POST /api/v1/cameras/{id}/viewers`. API cũ có `profileId` vẫn yêu cầu chia sẻ hồ sơ trước khi cấp quyền xem camera. Thu hồi quyền xem qua `DELETE /api/v1/cameras/{id}/viewers/{userId}`. Sau nâng cấp V9, các quyền cũ vẫn phụ thuộc vào việc chia sẻ hồ sơ ban đầu cho đến khi chủ camera cấp lại quyền trực tiếp.

## API bổ sung

Tất cả prefix /api/v1; tất cả cần Bearer token.

| Method | Đường dẫn | Quyền / kết quả |
|---|---|---|
| GET | /cameras/viewable | Owner hoặc thành viên có CAMERA_VIEW; danh sách metadata |
| GET | /cameras/{id}/status | Người được xem; state, checkedAt, error an toàn |
| POST | /cameras/{id}/check-connection | Owner; kiểm tra nguồn thật có timeout, trả trạng thái |
| PUT | /cameras/{id}/viewers/{userId} | Owner; thành viên hiện hữu; 204 |
| DELETE | /cameras/{id}/viewers/{userId} | Owner; thu hồi grant và phiên; 204 |
| POST | /cameras/{id}/stream-sessions | Người được xem; 201, id/streamToken/expiresAt/playlist |
| DELETE | /cameras/{id}/stream-sessions/{session} | Chính người tạo phiên; 204, lặp vẫn 204 |
| GET | /cameras/{id}/stream-sessions/{session}/hls/{file} | Bearer + X-Stream-Token; kiểm tra toàn bộ quyền mỗi request; no-store |
| GET | /camera-demo | HTML demo được bảo vệ |
| GET | /camera-demo/hls.min.js | Thư viện player được bảo vệ, license kèm resource |

API camera CRUD cũ vẫn owner-only. Trường status cũ giữ NOT_CONNECTED/DISABLED để tương thích. Trạng thái kết nối thực tế nằm ở API /status: NOT_CONNECTED, CONNECTING, ONLINE, OFFLINE, ERROR, DISABLED. Đây là lần quan sát gần nhất, không phải heartbeat liên tục. checkedAt lưu thời điểm; connection_error chỉ chứa thông báo an toàn. Không trả lỗi/raw body MediaMTX. Không phân biệt chắc chắn sai mật khẩu với mất mạng khi MediaMTX chỉ trả lỗi HLS chung; OFFLINE có thể do nguồn không sẵn sàng/codec không tương thích. ERROR biểu thị cấu hình/chính sách/server gặp lỗi. POST check có thể trả 200 với state ERROR/OFFLINE; POST tạo session trả 503 nếu server chưa sẵn sàng, 400 nếu nguồn vi phạm chính sách.

Mã lỗi: 401 thiếu/sai token tài khoản; 404 ngoài hồ sơ hoặc resource không có; 403 thành viên thiếu CAMERA_VIEW; 409 camera tắt; 410 phiên hết hạn/đóng hoặc token stream sai; 429 vượt giới hạn phiên; 502 lỗi nguồn video/codec; 503 MediaMTX chưa cấu hình/không truy cập được. Tạo phiên mới chưa bảo đảm nguồn online; request playlist mới thực sự chờ nguồn. Stream token chỉ trả khi tạo, không có API lấy lại token.

## Phiên và tài nguyên

Mặc định 4 phiên/camera, TTL 300 giây, cấu hình app.streaming.max-sessions-per-camera và app.streaming.session-seconds (giới hạn TTL 10–900 giây). Khóa hồ sơ serialize cấp quyền/tạo phiên để chặn vượt giới hạn do request đồng thời. Đổi cấu hình camera kết thúc các phiên cũ; đổi hồ sơ gỡ grants. Không tự gia hạn; hết 5 phút cần bắt đầu phiên mới.

Quyền được kiểm tra trước mỗi yêu cầu video. Không gửi thêm request sau khi hết quyền; request đang xử lý có timeout tối đa 12 giây và browser có thể giữ ít giây dữ liệu đã tải. Không thể thu hồi hình đã đến thiết bị. Demo giới hạn buffer, không lưu video. Bộ dọn mặc định mỗi 10 giây kết thúc phiên hết hạn/mất quyền và xóa path không còn phiên. MediaMTX đóng HLS muxer và nguồn on-demand sau 5 giây idle; path không có reader vẫn không kéo camera kể cả nếu backend mất kết nối tới admin API. Khi camera bị xóa, cấu hình on-demand còn lại ở MediaMTX không có reader sẽ ngừng kéo nguồn, và bị mất khi restart MediaMTX. Bản hiện tại không có hàng đợi xóa admin-path bền sau xóa camera.

MediaMTX tự kết nối lại nguồn khi còn reader. Player thử nối lại tối đa 3 lần khi lỗi mạng; lỗi 401/403/404/410 kết thúc xem. Sau thời gian gián đoạn dài có thể cần bấm Xem trực tiếp lại. Không coi mất hình là an toàn.

Request upstream thông thường timeout 12 giây, với thời gian kết nối tối đa 3 giây và giới hạn body 16 MB. HLS segment server giới hạn 8 MB. Luồng HLS đi qua backend nên chưa phù hợp tải lớn, chưa thử nhiều node. WebRTC mặc định dùng kết nối cục bộ, chưa triển khai TURN để xem từ xa.

## Cấu hình

| Biến | Mặc định |
|---|---|
| STREAMING_API_URL | http://127.0.0.1:9997 |
| STREAMING_HLS_URL | http://127.0.0.1:8888 |
| STREAMING_INTERNAL_PASSWORD | trống: fail closed, 503 khi truy cập server |
| CAMERA_ALLOWED_IPS | trống: không được kết nối nguồn nào |
| CAMERA_ALLOWED_PORTS | 554,8322 |
| CORS_ALLOWED_ORIGINS | http://localhost:5173 |

Giữ CAMERA_ENCRYPTION_KEY hiện tại. Không dùng secret test cho dữ liệu thật. Dùng HTTPS khi triển khai ngoài localhost; thông tin nhạy cảm chỉ đi trong mạng nội bộ tin cậy giữa backend và MediaMTX.

## Database và kiểm thử

V8__camera_streaming.sql thêm connection_status/last_checked_at/connection_error vào cameras; tạo camera_view_grants và camera_stream_sessions, FK cascade khi xóa camera. Không sửa V1–V7, giữ ddl-auto=validate. Phiên lưu started_at/expires_at/ended_at, user, hash token và hash phiên bản nguồn. Dữ liệu phiên đã kết thúc hiện chưa tự xóa theo retention.

CameraStreamingIntegrationTest mock MediaMtxClient, kiểm tra owner, người ngoài, grant riêng, thu hồi/regrant, camera tắt, offline/server failure, bí mật, token sai, hết hạn, dừng lặp, giới hạn phiên, bảo vệ demo và SSRF policy. MediaMtxNativeTest là opt-in `-Dcamera.native-test=true`, chạy binary chính thức trong target, kiểm tra config thật, add/get/delete API và từ chối anonymous ở admin/HLS. Bật thêm `-Dcamera.synthetic-test=true` để chạy FFmpeg/OpenH264 testsrc qua RTSP vào MediaMTX rồi đọc playlist/segment HLS thật. Đây không phải test camera vật lý.

Kết quả cuối và danh sách file: [CAMERA_STREAMING_REPORT.md](../reports/CAMERA_STREAMING_REPORT.md).

## Tài liệu đã đối chiếu

- [Cấu hình chính thức MediaMTX v1.15.4](https://github.com/bluenviron/mediamtx/blob/v1.15.4/mediamtx.yml).
- [Control API đúng phiên bản v1.15.4](https://github.com/bluenviron/mediamtx/blob/v1.15.4/api/openapi.yaml).
- [hls.js v1.6.13](https://github.com/video-dev/hls.js/tree/v1.6.13).
