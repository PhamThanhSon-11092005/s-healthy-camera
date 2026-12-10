# Giám sát an toàn tại nhà bằng Camera AI

Bản triển khai và kết quả kiểm thử ngày 28/11/2026 nằm trong [hướng dẫn giám sát AI](AI_MONITORING.md). Các phần bên dưới ghi lại kiến trúc và kế hoạch ở giai đoạn trước.

## Giai đoạn 1. Xác minh Samsung A21 qua website

Ngày 19/11/2026, kiểm thử nguồn vật lý Samsung A21 chạy ứng dụng IP Camera theo đường RTSP → MediaMTX 1.15.4 → Spring Boot HLS proxy → website hiện có. Chrome đăng nhập qua form thật, giải mã video 640×480 và báo số khung hình tăng từ 4 lên 18. Thử riêng qua API tải được master playlist, media playlist và đoạn video 3.232 byte. Yêu cầu video sau khi đóng phiên trả về HTTP 410. Nút Dừng giải phóng video và Đăng xuất trở về form đăng nhập.

Kiểm thử dùng tài khoản và hồ sơ tạm trong H2, đọc cấu hình nguồn A21 đã lưu từ PostgreSQL ở chế độ chỉ đọc. Thử nghiệm chưa bao gồm mất mạng dài hoặc hoạt động liên tục. Kết quả trình duyệt nằm trong `target/camera-phase1-a21-verification.log`.

Bộ Maven chạy 60 bài kiểm thử, gồm hai bài MediaMTX native và RTSP giả lập. Cả 60 đều đạt. JAR được đóng gói thành công sau khi dừng backend kiểm thử đang sử dụng tệp JAR.

Trên Windows, dùng [trình khởi động MediaMTX native](../../scripts/start-mediamtx-native.ps1) nếu Docker Desktop chưa chạy. API điều khiển và HLS trực tiếp của MediaMTX chỉ lắng nghe loopback. [Trình khởi động trang đăng nhập](../../scripts/serve-camera-demo.ps1) dùng JDK 21 để phục vụ tại [localhost:5173](http://localhost:5173). Các bước chạy backend và chọn camera có trong [hướng dẫn streaming](../guides/CAMERA_STREAMING.md).

## Phần đã có và phần cần phát triển

| Đã có | Cần phát triển |
| --- | --- |
| Đăng nhập bằng opaque Bearer token, quyền hồ sơ và `CAMERA_VIEW`, AES-256-GCM cho cấu hình camera. Website React + TypeScript dùng API hồ sơ, liên hệ và camera | Kết nối cảnh báo AI khi backend có API |
| RTSP, MediaMTX, phiên HLS và trạng thái từ lần quan sát gần nhất | Trạng thái giám sát liên tục, phân biệt nguồn mất hình và AI Worker mất kết nối |
| Hồ sơ người thân, quản lý liên hệ theo thứ tự ưu tiên, sự cố có xác nhận và lịch sử, thông báo trong ứng dụng | Nguồn sự cố và lịch sử cảnh báo camera, ghi nhận đồng ý nhận cuộc gọi, nhật ký kết quả gọi và luân chuyển liên hệ |

## Tổ chức các giai đoạn tiếp theo

### 2. Website React + TypeScript

Mã nguồn nằm ở `frontend/` với lệnh cài, build và chạy riêng. Website dùng các API đăng nhập, hồ sơ, camera, phiên HLS và liên hệ khẩn cấp của Spring Boot. Token đăng nhập và token stream giữ trong bộ nhớ của trang. Trình phát gửi Bearer và `X-Stream-Token` tới HLS proxy, tạo phiên theo camera được chọn và đóng phiên khi đổi camera, dừng hoặc đăng xuất. [Hướng dẫn và bảng API](../../frontend/README.md).

Samsung A21 được kiểm tra trên bản build React ngày 19/11/2026. Chrome giải mã video thật 640×480 ở kích thước desktop và giả lập điện thoại. Kiểm thử dùng cơ sở dữ liệu tạm H2 cùng địa chỉ và thông tin kết nối của nguồn A21 đã lưu.

Màn hình cảnh báo hiển thị trạng thái chưa có dữ liệu trong lúc chờ API cảnh báo camera.

### 3. AI Worker Python

Đặt mã nguồn ở `ai-worker/`, chạy như dịch vụ riêng. Hiện cấu hình MediaMTX tắt RTSP reader và backend thu hồi path khi hết phiên trình duyệt. Bổ sung RTSP reader trên mạng riêng với tài khoản chỉ đọc path được cấp và cơ chế giữ path theo phân công worker. Backend tiếp tục quản lý nguồn camera và giải mã credential. Worker nhận định danh camera và nguồn MediaMTX nội bộ được cấp quyền. Worker gửi heartbeat và sự kiện đã xác thực tới Spring Boot.

Worker theo dõi từng người qua nhiều khung hình. Nghi té ngã dựa trên chuyển động hạ độ cao và tư thế nằm duy trì sau chuyển động. Nằm bất động dựa trên tư thế nằm liên tục, độ dịch chuyển thấp, chất lượng track và vùng giám sát được cấu hình. Mất frame hoặc mất track làm gián đoạn bộ đếm. Cấu hình tối thiểu gồm ngưỡng tin cậy, thời gian xác nhận, dung sai mất track và khoảng chờ sau sự cố. Dùng các ca kiểm thử như ngồi xuống, cúi nhặt đồ, chủ động nằm nghỉ, bị che khuất và luồng mất hình để đo cảnh báo sai. Hiển thị riêng trạng thái kết nối camera và heartbeat worker.

### 4. Cảnh báo và cuộc gọi mô phỏng

Dùng migration mới cho sự kiện camera, chống trùng, đồng ý nhận cuộc gọi, kết quả từng lần gọi và hàng đợi xử lý bền trong PostgreSQL. Camera, loại cảnh báo và định danh sự kiện từ worker phải truy vết được. Tích hợp luồng xác nhận sự cố hiện có với kiểm tra quyền xem camera. Xác nhận qua website dừng các lần gọi dự phòng đang chờ.

Chạy provider giả lập trước để kiểm thử các tình huống xác nhận, bận máy, không trả lời, lỗi nhà cung cấp và callback đến lặp. Liên hệ kế tiếp chỉ đủ điều kiện khi đã đăng ký và đồng ý nhận cuộc gọi. Chỉ bật provider thật sau khi có kết quả giả lập và xác nhận của người dùng. Cuộc gọi chỉ tới người thân đủ điều kiện.
