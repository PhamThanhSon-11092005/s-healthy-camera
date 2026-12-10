# Nghiệm thu phát hiện té ngã và gọi cảnh báo

## Chạy thử từ camera

1. Dùng tài khoản và dữ liệu thử riêng. Trong **Liên hệ khẩn cấp**, tạo hai liên hệ thử, đặt thứ tự ưu tiên, xác nhận đã đồng ý và chọn **Dùng dự phòng khi camera chưa xác định được người**. Với camera thuộc một hồ sơ, liên hệ dự phòng nằm trong hồ sơ đó. Camera gia đình dùng liên hệ được đánh dấu dự phòng của chủ camera.
2. Chạy PostgreSQL, MediaMTX, backend và frontend theo [hướng dẫn S-Healthy](CAMERA_STREAMING.md). Tạo camera RTSP ở trạng thái bật. Giám sát chạy tự động khi worker được khởi chạy. Lấy ID qua `GET /api/v1/cameras/viewable` bằng tài khoản chủ camera.
3. Đặt `MONITOR_CAMERA_ID`, `MONITOR_KEY`, `MONITOR_MOCK_CALLBACK_KEY` trong terminal backend. Hai khóa riêng dài ít nhất 32 ký tự. Chọn `MONITOR_VOICE_MODE=mock` và `MONITOR_ALLOW_REPLAY=false`, rồi khởi động lại backend bằng `.\scripts\start-backend.ps1`.
4. Đặt cùng `MONITOR_CAMERA_ID` và `MONITOR_KEY` cho tiến trình Python. Dùng nguồn RTSP thử phát clip mẫu, mở **Camera trực tiếp** xem trạng thái, sau đó đóng trang web. Worker đọc HLS qua phiên nội bộ MediaMTX. Xác nhận sự kiện và các lần gọi trong **Cảnh báo AI** hoặc `GET /api/v1/ai-alerts`.

```powershell
python worker/monitor.py live --model 'D:/du-lieu/pose_landmarker_lite.task'
```

Để worker đối chiếu khuôn mặt, cài `worker/requirements-face.txt`, giữ frontend đang phục vụ `monitor-face.html` và thêm `--face-page http://127.0.0.1:5174/monitor-face.html` cùng `--chromium '<đường-dẫn-Chrome>'`. Đăng ký ảnh được đồng ý trong hồ sơ. Chủ hồ sơ có thể tạm dừng, bật lại hoặc xóa mẫu. Hệ thống đối chiếu mẫu đã mã hóa trong phạm vi camera và chỉ trả tên cho người có quyền hồ sơ.

Để kiểm tra gọi dự phòng bằng mô phỏng, điền `MONITOR_MOCK_CALLBACK_KEY` trong terminal rồi dùng ID ở `calls`. Gửi `0` cho lượt đầu để xếp lượt tiếp theo. Gửi `1` để kiểm tra xác nhận và hủy lượt còn đang chờ gửi.

```powershell
.\scripts\confirm-mock-call.ps1 -CallId '<id-luot-goi>' -Digit 1
```

Với cuộc gọi thật đã được cho phép và một số thử đã đồng ý, dùng cơ sở dữ liệu thử và đặt `MONITOR_VOICE_MODE=twilio`, `TWILIO_ACCOUNT_SID`, `TWILIO_API_KEY_SID`, `TWILIO_API_KEY_SECRET`, `TWILIO_AUTH_TOKEN`, `TWILIO_CALLER_ID` và `TWILIO_CALLBACK_ORIGIN`. Callback HTTPS phải tới đúng `/api/internal/monitor/twilio/{callId}/digit` và `/status`. TwiML dùng `Google.vi-VN-Standard-A`, ngôn ngữ `vi-VN` và nhận một phím DTMF. Kiểm tra điện thoại đổ chuông, nội dung phát và trạng thái sau phím `1`. [Twilio Say](https://www.twilio.com/docs/voice/twiml/say) · [Twilio Gather](https://www.twilio.com/docs/voice/twiml/gather)

Một cảnh báo chưa xác định được người được lưu ở cấp camera và gửi thông báo cho chủ camera. Khi gắn hồ sơ sau kiểm tra, sự cố chăm sóc dùng cùng cảnh báo và giữ nguyên lịch sử gọi. Xác nhận qua điện thoại, tiếp nhận trên web và kết quả kiểm tra là các trạng thái riêng. Nếu nhà cung cấp có thể đã nhận yêu cầu và phản hồi bị mất, hệ thống chờ callback đã xác thực trước khi tiếp tục.

`MONITOR_MAX_CALL_ATTEMPTS=0` dùng hết danh sách đủ điều kiện. Đặt một số dương để giới hạn số lần thử. Cùng một số chuẩn hóa chỉ được xếp một lần trong mỗi cảnh báo.

## Đánh giá URFD

Giữ các ZIP ảnh RGB Camera 0, CSV đồng bộ và tệp nhãn trong thư mục dữ liệu riêng. URFD cấp phép CC BY-NC-SA 4.0 cho nghiên cứu phi thương mại. Trích dẫn Bogdan Kwolek và Michal Kepski, *Human fall detection on embedded platforms using depth maps and wireless accelerometer*, Computer Methods and Programs in Biomedicine 117(3), 489–501, 2014. [Nguồn chính thức URFD](https://fenix.ur.edu.pl/~mkepski/ds/uf.html)

```powershell
python worker/evaluate_urfd.py --dataset 'D:/du-lieu/URFD' `
  --model 'D:/du-lieu/pose_landmarker_lite.task' --config worker/ur-demo-config.json `
  --calibration fall-01 fall-02 fall-03 fall-04 fall-05 fall-06 adl-01 adl-02 adl-03 adl-04 adl-05 adl-06 `
  --evaluation fall-07 fall-08 fall-09 adl-07 adl-08 adl-09 `
  --output 'D:/du-lieu/urfd-report.json'
```

Lệnh dùng cùng bộ xử lý tư thế theo thời gian với chế độ camera. Phép đo dùng mốc đầu tiên nhãn chuyển tiếp `0` của Camera 0. Kết quả xuất cấu hình và mã băm, tên chuỗi, số cảnh báo, cảnh báo dư trong chuỗi và độ trễ đo được. Dữ liệu được chia theo chuỗi vì chưa xác minh được danh tính người tham gia.

## Kết quả kiểm thử ngày 28/11/2026

| Tập | Chuỗi | Té phát hiện | Bỏ sót | Chuỗi sinh hoạt báo nhầm | Cảnh báo té dư | Độ trễ phát hiện |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| Khảo sát trước hiệu chỉnh, `fall-02`–`06`, `adl-02`–`04` | 8 | 1/5 | 4 | 0/3 | 0 | 0,934 giây |
| Hiệu chỉnh v2, `fall-01`–`06`, `adl-01`–`06` | 12 | 5/6 | 1 | 0/6 | 0 | 0,868–1,168 giây |
| Đánh giá v2, `fall-07`–`09`, `adl-07`–`09` | 6 | 3/3 | 0 | 0/3 | 0 | 0,734–1,068 giây |

Tập khảo sát đã được đưa vào phần hiệu chỉnh sau khi xem kết quả. Các chuỗi 07–09 được giữ riêng cho lần đánh giá v2. Chuỗi `fall-05` mất điểm tư thế trước khi xác nhận đủ thời gian. Độ trễ ở bảng đo từ nhãn chuyển tiếp đến sự kiện AI, chưa gồm truyền RTSP, HLS hoặc thời gian đổ chuông. Cấu hình v2 có SHA-256 `d717496e9bdcdd57dab04b0f656f2355a39d55683cee8fc2ae47967bbaeba85b`. [Báo cáo đo URFD](../../target/fall-lab/urfd-v2-report.json)

- Frontend build, backend đóng gói thành công. Bộ mặc định trên H2 có 72 ca đạt và 2 ca MediaMTX opt-in. Hai ca MediaMTX đạt khi chạy riêng. PostgreSQL thử riêng đạt 8 ca, gồm nâng dữ liệu cũ qua Flyway. Worker đạt 13 ca, gồm ngồi nhanh, cúi, ngồi xổm, nằm chủ động, người đã nằm, hai người giao nhau, gián đoạn hình và gửi lại sự kiện.
- Clip URFD phát qua RTSP, MediaMTX và worker `live`, sau khi đóng phiên xem, tạo một cảnh báo camera và xếp một cuộc gọi mô phỏng. Xác minh chuyển sang liên hệ dự phòng, khởi động lại backend, gửi lặp phím `1` và hủy lượt đang chờ trong khi worker đã dừng. [Nhật ký chạy xuyên suốt](../../target/fall-lab/phone-completion-native.log)
- Chrome xác nhận trang cảnh báo hiện lịch sử liên hệ và lưu kết quả kiểm tra riêng. Trang liên hệ hiển thị trạng thái đồng ý và dùng dự phòng. Thử dừng worker giữa luồng gọi cho thấy heartbeat chuyển sang `STALE`. [Nhật ký Chrome và xác nhận heartbeat](../../target/fall-lab/phone-completion-browser.log)
- Kiểm thử mẫu nhận diện và callback dùng dữ liệu giả lập. Chưa xác minh toàn bộ ca người thật đã đăng ký phát hiện té trên camera vật lý. Chưa xác minh đổ chuông, phát lời thoại hoặc phím `1` trên điện thoại thật.
