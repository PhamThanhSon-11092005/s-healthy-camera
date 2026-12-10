# Cấu trúc dự án S-Healthy

```text
.
├── src/main/java/com/app_theo_doi_suc_khoe/
│   ├── auth/                    phiên và xác thực
│   ├── camera/                  quản lý camera, HLS, WebRTC và cấp quyền xem
│   ├── common/                  kiểu dữ liệu và tiện ích backend dùng chung
│   ├── config/                  cấu hình bảo mật và OpenAPI
│   ├── diary/, incident/, measurement/
│   ├── medical/document/        tài liệu y tế, storage và cleanup
│   ├── monitor/, notification/, profile/
│   └── reminder/, sharing/, shift/, sos/
├── src/main/java/db/migration/  Flyway Java
├── src/main/resources/         cấu hình, tài nguyên demo và Flyway SQL
├── src/test/java/com/app_theo_doi_suc_khoe/
│   ├── camera/                  native MediaMTX
│   └── integration/             API tests và fixture dùng chung
├── frontend/
│   ├── index.html, monitor-face.html
│   ├── src/app/api/             facade và kiểu API
│   ├── src/features/            giao diện theo nghiệp vụ
│   ├── src/pages/               màn hình tổng hợp
│   ├── src/shared/ui/           thành phần dùng chung
│   └── tests/                   kiểm thử pose
├── worker/
│   ├── monitor.py               CLI
│   ├── integrations/            backend/media bridge và outbox
│   └── experiments/             kiểm thử nghiên cứu
├── deploy/                      MediaMTX configuration
├── scripts/camera-demo/         Java launcher và trang đăng nhập demo
└── docs/{architecture,api,features,guides,reports,postman}/
```

## Module và luồng dữ liệu

| Khu vực | Trách nhiệm |
| --- | --- |
| Auth, profile và sharing | Quản lý phiên opaque, hồ sơ, người chăm sóc và quyền truy cập. |
| Medical, measurements, diary, reminder và shift | Quản lý hồ sơ y tế, đo lường, nhật ký, lịch nhắc và ca chăm sóc. |
| Incident, notification và SOS | Nhận và lưu các sự kiện chăm sóc, trạng thái và thông báo. |
| Camera và monitor | Quản lý camera, quyền xem, luồng MediaMTX, phiên worker và sự kiện giám sát. |
| Frontend | Đăng nhập, định tuyến hash, màn hình chăm sóc và giao diện camera. `monitor-face.html` phục vụ cầu nối nhận diện local. |
| Worker | Xử lý đầu vào pose, trao đổi với backend và lưu sự kiện chờ gửi trong SQLite outbox. |

Frontend gọi Spring Boot qua API facade. Backend kiểm tra phiên và quyền trước khi xử lý dữ liệu PostgreSQL hoặc cấp phiên xem. MediaMTX phục vụ media cho các luồng camera. Worker dùng integration adapters để giao sự kiện đã xử lý về backend. Tài liệu y tế lưu nội dung trong vùng storage và giữ metadata, quyền và tác vụ dọn dẹp ở backend.

## Điểm vào và lệnh chạy

- Backend dùng `AppTheoDoiSucKhoeApplication`. Launcher local `SHealthyLocalApplication` phối hợp các tiến trình local.
- Frontend giữ hai Vite HTML inputs `index.html` và `monitor-face.html`.
- Worker giữ `python worker/monitor.py`. Dùng `python worker/monitor.py --help` để xem các lệnh hiện hành.
- Demo camera giữ `.\scripts\serve-camera-demo.ps1` và trang loopback `http://127.0.0.1:5173/`.

Hướng dẫn khởi động project ở [README](../../README.md). Backend có script `.\scripts\start-backend.ps1`. Frontend có `npm.cmd run dev` từ `frontend`. Xem [hướng dẫn camera](../guides/CAMERA_STREAMING.md) để cấu hình vòng đời MediaMTX.

## Kiểm thử

Chạy Java với JDK 21 và Maven Wrapper trên dữ liệu cô lập. Các lệnh chính là `.\mvnw.cmd -o --no-transfer-progress test` và `.\mvnw.cmd -o --no-transfer-progress package`. Chạy `npm.cmd run typecheck` và `npm.cmd run build` từ `frontend`. Chạy pose test từ root bằng `node --test --test-isolation=none frontend/tests/poseTracking.test.mjs`. Hai suite worker dùng `python -B worker/test_monitor.py -v` và `python -B worker/experiments/test_motion_research.py -v`.

## Tra cứu và đặt mã mới

Bắt đầu ở package hoặc feature chịu trách nhiệm cho hành vi. Đặt UI riêng cùng feature, UI dùng chung dưới `shared/ui`, và API dùng xuyên tính năng ở facade hiện có. Tài liệu có [API](../api/API.md), [Swagger](../api/SWAGGER.md), [HTTP requests](../api/http), [Postman](../postman/README.md) và [giám sát AI](../features/AI_MONITORING.md). Duy trì hướng dẫn dự án trong [AGENTS.md](../../AGENTS.md).
