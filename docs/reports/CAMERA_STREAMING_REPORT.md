# Báo cáo triển khai Camera Streaming — 13/11/2026

> Kết quả kiểm thử Samsung A21 ngày 19/11/2026 được ghi riêng trong [kế hoạch giám sát an toàn](../features/CORE_MONITORING.md).

## Kết quả chức năng

Đã viết mã và tích hợp trực tiếp backend: MediaMTX 1.15.4, HLS fMP4 qua proxy Spring Boot; kiểm tra nguồn camera đã lưu; trạng thái kết nối/lỗi an toàn; grant CAMERA_VIEW riêng; phiên ngắn hạn, chống vượt giới hạn, thu hồi và hết hạn; bảo vệ playlist/segment; kiểm soát IP nguồn; dọn phiên và nguồn on-demand. Có demo HTML/JS được xác thực, player hls.js 1.6.13 đóng gói cục bộ, bắt đầu/dừng và retry có giới hạn. Opaque Bearer token và AES-256-GCM cũ được giữ.

Không có Git repository trong workspace khi chạy git status ở cả workspace root và thư mục pom.xml; không thể cung cấp git diff/commit. Không sửa migration V1–V7, không chạy clean, không xóa target/volume và không thay secret vận hành. Đã đọc README, CAMERA, API, FAMILY_SCOPE, HEALTH_MODULES, IMPLEMENTATION_REPORT, các class camera/sharing/auth/security, migrations và test hiện có trước khi sửa.

## File mới

Trong `src/main/java/com/app_theo_doi_suc_khoe/camera/`:

- CameraNetworkPolicy.java: allowlist IPv4/port, chặn đích nguy hiểm.
- MediaMtxClient.java: client API/HLS nội bộ, cấu hình nguồn mã hóa, giới hạn body/timeout, playlist an toàn.
- CameraStreamingService.java: quyền, trạng thái, phiên, cleanup.
- CameraStreamingController.java: API streaming và grants.
- CameraDemoController.java: phục vụ demo/player có Bearer auth.

Các file còn lại:

- src/main/resources/db/migration/V8__camera_streaming.sql.
- src/main/resources/camera-demo/index.html.
- src/main/resources/camera-demo/hls.min.js.
- src/main/resources/camera-demo/HLS-LICENSE.
- src/test/java/com/app_theo_doi_suc_khoe/CameraStreamingIntegrationTest.java.
- src/test/java/com/app_theo_doi_suc_khoe/MediaMtxNativeTest.java.
- deploy/mediamtx.yml.
- compose.camera.yaml.
- scripts/initialize-streaming-env.ps1.
- scripts/serve-camera-demo.ps1.
- scripts/camera-demo/camera-demo.html.
- docs/CAMERA_STREAMING.md.
- docs/CAMERA_STREAMING_REPORT.md.

Artifacts hỗ trợ và log dưới target/camera-tools, target/camera-*.log không tham gia mã runtime; giữ nguyên artifacts cũ.

## File chỉnh sửa

- CameraService.java: thay cấu hình kết thúc phiên cũ, reset trạng thái thực, đổi hồ sơ gỡ grant.
- CareTeamService.java: thu hồi chia sẻ đồng thời gỡ quyền camera và kết thúc phiên.
- config/SecurityConfig.java: cho phép X-Stream-Token trong CORS; không mở public endpoint video/demo.
- src/main/resources/application.properties: cấu hình streaming và allowlist từ environment.
- scripts/start-backend.ps1: cho phép nạp biến streaming từ .env.
- README.md, docs/features/CAMERA.md, docs/api/API.md, docs/architecture/PROJECT_SUMMARY.md, docs/api/SWAGGER.md: cập nhật/liên kết phạm vi streaming hiện tại.
- docs/reports/IMPLEMENTATION_REPORT.md: liên kết báo cáo bổ sung.

compose.yaml giữ nguyên nội dung service/volume PostgreSQL; phần MediaMTX tách trong overlay để lệnh database cũ không yêu cầu secret mới.

## API và database

10 thao tác HTTP bổ sung: GET viewable; GET status; POST check-connection; PUT/DELETE viewers; POST/DELETE stream-sessions; GET tài nguyên HLS; GET HTML demo; GET JS player. Đường dẫn, request/response, quyền và mã lỗi có trong [CAMERA_STREAMING.md](../guides/CAMERA_STREAMING.md).

V8 thêm 3 cột trạng thái vào cameras, hai bảng camera_view_grants và camera_stream_sessions cùng index/FK. Tổng hiện tại: 28 bảng ứng dụng, 8 migration, 111 Java chính, 16 controller, 108 thao tác HTTP trong mã (100 ở chế độ gia đình). Các số 26/7/106/14/98 trong phần tài liệu giai đoạn trước là số cũ.

## Cách chạy và kết nối camera

Hướng dẫn đầy đủ, biến môi trường và API cấp quyền: [CAMERA_STREAMING.md](../guides/CAMERA_STREAMING.md).

```powershell
.\scripts\initialize-streaming-env.ps1
# Thêm CAMERA_ALLOWED_IPS đúng của camera vào .env, giữ secret và encryption key cũ.
docker compose -f compose.yaml -f compose.camera.yaml --profile camera up -d mediamtx
.\scripts\start-backend.ps1
```

Terminal khác: `.\scripts\serve-camera-demo.ps1`; mở http://localhost:5173 trong Chrome/Edge, đăng nhập, chọn camera, Xem trực tiếp/Dừng. Camera phải được tạo trước bằng API CRUD với URL RTSP đúng nhà sản xuất, credentials tách riêng và enabled=true. POST check-connection xác minh nguồn, GET status đọc kết quả mới nhất. Không tự giả định đường dẫn RTSP camera của người dùng.

## Bằng chứng kiểm thử

- Bộ 49 test cũ giữ nguyên và tiếp tục đạt; 9 test tích hợp camera mới dùng mock MediaMtxClient kiểm tra auth/quyền/thu hồi/phiên/offline/server down/secret/network policy/demo.
- Native MediaMTX test dùng binary Windows v1.15.4 tải chính thức, kiểm tra Control API và chặn anonymous ở API lẫn HLS. Đã phát hiện và sửa lỗi cấu hình: phiên bản này cần biến môi trường MTX_AUTHINTERNALUSERS_0_*, không đọc danh sách JSON theo cách thử ban đầu.
- Test RTSP giả lập dùng FFmpeg 7.1 từ artifact JavaCPP `org.bytedeco:ffmpeg:7.1-1.5.11:windows-x86_64` chỉ trong target, encoder libopenh264, hình testsrc 320×240/15 fps; một MediaMTX làm nguồn RTSP có mật khẩu, một MediaMTX nhận RTSP rồi phát HLS. Client Java thật tải được master playlist, media playlist và segment >100 byte. Đây là video giả lập, không camera vật lý, không kiểm tra độ chính xác AI.
- Edge headless smoke: mã demo thực chạy với fetch/HLS stub, tải được danh sách camera, bắt đầu và dừng phiên; DOM có data-smoke=PASS. Artifact target/camera-tools/edge-dom.html. Đây là kiểm tra giao diện với API mô phỏng, không phải xác nhận browser đã decode video camera thật. Chưa chạy Chrome.

Lệnh tái hiện bộ kiểm thử thường: `.\mvnw.cmd test`, `.\mvnw.cmd package`. Native test là opt-in, cần MediaMTX binary dưới target/camera-tools/mediamtx/mediamtx.exe; synthetic test cần FFmpeg dưới target/camera-tools/ffmpeg và IPv4 local thuộc mạng riêng. Các công cụ này không thành dependency production.

Lệnh kiểm thử đầy đủ trong môi trường thực hiện:

```powershell
.\mvnw.cmd package '-Dcamera.native-test=true' '-Dcamera.synthetic-test=true'
# PostgreSQL TEST_DB_* trỏ riêng 127.0.0.1:55453/shealthy_camera_test:
.\mvnw.cmd test '-Dcamera.native-test=true' '-Dcamera.synthetic-test=true'
```

PostgreSQL 18 kiểm thử được khởi tạo riêng dưới target/camera-tools/pg-stream-test, user camera_test, listen loopback, không nạp .env và không dùng database vận hành. Flyway chạy V1–V8 thật trên H2 và PostgreSQL; kết quả cuối xem phần xác nhận ở cuối báo cáo.

Các lỗi trung gian đã sửa: helper test đọc HLS như JSON; env auth MediaMTX sai dạng; FFmpeg native không có libx264 nên dùng libopenh264. Lần thử Maven offline ban đầu gặp metadata plugin cache thiếu; chạy Wrapper với quyền truy cập cache/network đã khắc phục, không đổi pom.xml. PostgreSQL initdb ban đầu bị restricted-token sandbox; chạy ngoài sandbox tạo instance test riêng thành công.

## Giới hạn và giai đoạn AI

Chưa có camera IP vật lý do chưa có nguồn/credentials thật được cung cấp. Chưa xác nhận end-to-end camera thật → browser decode, chưa kiểm thử codec của thiết bị cụ thể, outage dài hoặc tải lớn. Docker CLI không có trong PATH nên chưa chạy Compose; đã kiểm chứng config và auth bằng binary MediaMTX đúng phiên bản. Không tự thêm allowlist/secret cho camera vận hành.

Đã có nền streaming để bắt đầu thiết kế tích hợp AI nội bộ; chưa sẵn sàng tuyên bố AI Fall Detection hoàn thành. Cần kiểm chứng camera thật/codec/độ trễ, thiết kế worker và quyền nguồn nội bộ, đánh giá phát hiện té ngã, rồi nối sự cố/bằng chứng/cảnh báo. Không public RTSP/MediaMTX cho AI tùy ý.

Các giới hạn vận hành: HLS có độ trễ, WebRTC chưa có; không phân loại chắc lỗi mật khẩu camera với mạng/codec khi upstream chỉ báo lỗi chung; trạng thái là lần quan sát gần nhất; chưa có lịch sử lỗi dài hạn, retention phiên hoặc hàng đợi xóa admin-path bền cho camera đã xóa. Bản hiện tại dùng on-demand để ngừng kéo nguồn khi không còn reader. Nguồn camera tin cậy cần egress firewall khi triển khai Internet, đặc biệt chống redirect RTSP ngoài allowlist. Chi tiết thời hạn/quyền và các giới hạn ở tài liệu triển khai.

## Xác nhận kiểm thử cuối

| Môi trường/lệnh | Kết quả | Log |
|---|---|---|
| H2, mvnw.cmd package với cả native-test và synthetic-test bật | 60 tests, 0 failures/errors/skipped; BUILD SUCCESS, JAR đóng gói | target/camera-h2-package.log |
| PostgreSQL 18 riêng, mvnw.cmd test với cả hai cờ bật | 60 tests, 0 failures/errors/skipped; BUILD SUCCESS | target/camera-postgres-test.log |
| MediaMTX + FFmpeg thật, chạy riêng lớp native/synthetic | 2/2 đạt, playlist và segment có dữ liệu | target/camera-synthetic.log |
| Edge headless, HTML demo thực với API/player stub | data-smoke=PASS; tải danh sách, bắt đầu/dừng | target/camera-tools/edge-dom.html |

Sau kiểm thử đã đóng gói lại bằng `mvnw.cmd package -DskipTests` để đồng bộ bản HTML mới nhất đã qua Edge smoke vào JAR; không thay logic Java sau bộ kiểm thử cuối. PostgreSQL kiểm thử riêng được dừng sau khi hoàn tất; thư mục dữ liệu và log giữ nguyên. Không có kiểm thử camera vật lý hoặc browser decode luồng camera thật.
