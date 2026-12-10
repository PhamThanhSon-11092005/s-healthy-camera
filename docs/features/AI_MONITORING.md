# Giám sát nghi ngờ té ngã và nằm bất động

S-Healthy dùng Python, OpenCV và MediaPipe Pose Landmarker Lite để đọc một nguồn camera được gán cho worker. Spring Boot lưu sự kiện và hàng đợi gọi. React hiển thị tín hiệu, tiến độ liên hệ và kết quả kiểm tra. Chế độ mặc định mô phỏng cuộc gọi bằng bản ghi trong PostgreSQL. Xem [hướng dẫn nghiệm thu](../guides/FALL_ACCEPTANCE.md).

## Dữ liệu và công cụ

Bộ [UR Fall Detection Dataset](https://fenix.ur.edu.pl/mkepski/ds/uf.html) do University of Rzeszow công bố theo CC BY-NC-SA 4.0 cho nghiên cứu phi thương mại. Khi sử dụng, trích dẫn Bogdan Kwolek và Michał Kępski, *Human fall detection on embedded platform using depth maps and wireless accelerometer*, Computer Methods and Programs in Biomedicine 117(3), 489–501, 2014. Liên hệ tác giả trước khi dùng thương mại. Giữ dữ liệu nguồn, mô hình và bản xem thử có hình người trong thư mục cục bộ ngoài Git. Pose Landmarker Lite tải từ [Google AI Edge](https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker).

Chạy từ thư mục gốc bằng PowerShell và Python 3.12 x64. `target/fall-lab` đã nằm trong vùng bỏ qua của Git.

```powershell
$lab = 'target/fall-lab'
New-Item -ItemType Directory -Force $lab | Out-Null
$base = 'https://fenix.ur.edu.pl/mkepski/ds/data'
foreach ($clip in 'fall-01', 'adl-01', 'fall-02', 'adl-02') {
    foreach ($suffix in '-cam0-rgb.zip', '-data.csv') {
        $name = $clip + $suffix
        curl.exe --fail --location "$base/$name" --output "$lab/$name"
        if ($LASTEXITCODE) { throw "Tải thất bại $name" }
    }
}
curl.exe --fail --location "$base/urfall-cam0-falls.csv" --output "$lab/urfall-cam0-falls.csv"
curl.exe --fail --location 'https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task' --output "$lab/pose_landmarker_lite.task"
python -m venv "$lab/venv"
$py = "$lab/venv/Scripts/python.exe"
& $py -m pip install -r worker/requirements.txt
```

Nếu máy không tải được tệp, dùng liên kết tại trang UR Fall để tải ở máy khác rồi chép vào thư mục cục bộ. Worker đọc ZIP ảnh có số cuối tên, thư mục đã giải nén hoặc video local. Với UR Fall, CSV đồng bộ cột 1 là khung hình và cột 2 là mili giây. Mã lấy mốc theo số khung hình, kiểm tra thời gian tăng dần và giữ khoảng trống nếu ảnh bị thiếu. Với video, OpenCV đọc timestamp giải mã. Chỉ dùng `--fps` khi biết tốc độ cố định và nguồn thiếu timestamp.

SHA-256 của trọng số Lite v1 dùng trong thử nghiệm là `59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a`.

## Phát lại video và xem tín hiệu

```powershell
foreach ($clip in 'fall-01', 'adl-01', 'fall-02', 'adl-02') {
    $reference = @()
    if ($clip.StartsWith('fall')) { $reference = @('--ur-labels', "$lab/urfall-cam0-falls.csv") }
    & $py worker/monitor.py analyze "$lab/$clip-cam0-rgb.zip" --sync "$lab/$clip-data.csv" `
      --model "$lab/pose_landmarker_lite.task" --config worker/ur-demo-config.json --max-people 1 `
      --output "$lab/final/$clip" @reference
    if ($LASTEXITCODE) { throw "Phân tích thất bại $clip" }
}
& $py worker/test_monitor.py -v
& $py worker/verify_video_interruptions.py "$lab/fall-01-cam0-rgb.zip" "$lab/fall-01-data.csv" "$lab/pose_landmarker_lite.task"
& $py worker/verify_video_immobility.py "$lab/fall-02-cam0-rgb.zip" "$lab/fall-02-data.csv" "$lab/pose_landmarker_lite.task"
& $py worker/verify_video_multiple_people.py "$lab/fall-01-cam0-rgb.zip" "$lab/fall-01-data.csv" "$lab/pose_landmarker_lite.task"
```

Mỗi lượt tạo MP4 có hình người que từ vai, hông, gối, cổ chân, CSV tín hiệu và JSON sự kiện. Biểu đồ hiển thị hông theo phần trăm chiều cao ảnh, chiều dương xuống dưới, góc thân theo độ với 0° là thẳng đứng, và chuyển động theo chiều dài thân mỗi giây. Vạch đỏ là mốc luật phát hiện. Vạch vàng là mốc tham chiếu, lấy từ khung đầu tiên được gán nhãn chuyển tiếp trong tệp đặc trưng độ sâu của UR Fall, hoặc từ `--reference <giây>` do người kiểm thử cung cấp. Luật chỉ đọc ảnh RGB cùng timestamp. Video ghi ra có tốc độ khung hình cố định để dễ xem. Luật và JSON giữ thời gian gốc.

Luật FALL cần hông hạ nhanh từ tư thế thẳng, thân chuyển gần ngang, nằm trong vùng giám sát và giữ tư thế thấp đủ lâu. IMMOBILITY cần điểm cơ thể đủ tin cậy và chuyển động thấp liên tục khi nằm trong vùng giám sát. Mất điểm, khoảng trống timestamp, vượt vùng và khung hình lặp ngắt bộ đếm liên tục. Worker giữ định danh sự kiện trong một diễn tiến và gửi IMMOBILITY tiếp nối một FALL với ID tham chiếu. Máy chủ gộp diễn tiến và ghi thêm mục lịch sử trên sự cố đã gắn hồ sơ.

`worker/ur-demo-config.json` đặt thời gian xác nhận tư thế thấp 0,16 giây cho bản phát công khai một người. Mặc định của worker là 0,4 giây, 12 giây ít cử động, tối đa bốn người và vùng giám sát theo tọa độ ảnh `[xmin, ymin, xmax, ymax]` trong khoảng 0–1. Có thể cấu hình lại bằng `--config`. Chỉnh ngưỡng riêng cho từng góc máy. Đang chủ động nằm yên lâu trong vùng sàn cũng có thể thỏa luật IMMOBILITY.

## Demo trên web và gọi mô phỏng

1. Chạy backend và frontend trên dữ liệu thử riêng. Tạo tài khoản chủ camera và hồ sơ mẫu. Tạo liên hệ thử với trạng thái đồng ý nhận cuộc gọi và đánh dấu dùng dự phòng khi chưa xác định được người. Camera đang bật tự tham gia giám sát khi worker được khởi chạy. Lấy UUID camera từ `GET /api/v1/cameras/viewable` bằng token tài khoản chủ. Với replay, nguồn RTSP hợp lệ về cú pháp là đủ.
2. Khởi động lại backend với các biến dưới đây. Dùng hai bí mật riêng, ngẫu nhiên và dài ít nhất 32 ký tự. Đặt các biến trong terminal backend, giữ lại `MONITOR_KEY` cho terminal worker và `MONITOR_MOCK_CALLBACK_KEY` cho terminal mô phỏng. `scripts/start-backend.ps1` nhận các biến này từ terminal, cùng cấu hình PostgreSQL và camera hiện có.

```powershell
$env:MONITOR_CAMERA_ID = '<UUID-camera>'
$env:MONITOR_KEY = '<khóa worker URL-safe>'
$env:MONITOR_ALLOW_REPLAY = 'true'
$env:MONITOR_VOICE_MODE = 'mock'
$env:MONITOR_MOCK_CALLBACK_KEY = '<khóa callback riêng>'
$env:MONITOR_CALL_TIMEOUT = 'PT90S'
$env:MONITOR_MAX_CALL_ATTEMPTS = '2'
.\scripts\start-backend.ps1
```

```powershell
# Terminal frontend từ thư mục gốc
Set-Location frontend
npm.cmd run build
npm.cmd run preview
```

3. Trong terminal worker ở thư mục gốc, đặt `MONITOR_CAMERA_ID`, `MONITOR_KEY` rồi chạy lệnh phát lại có `--replay`.

```powershell
& $py worker/monitor.py analyze "$lab/fall-01-cam0-rgb.zip" --sync "$lab/fall-01-data.csv" `
  --model "$lab/pose_landmarker_lite.task" --config worker/ur-demo-config.json --max-people 1 `
  --ur-labels "$lab/urfall-cam0-falls.csv" --output "$lab/fall-demo" --replay
```

4. Mở `http://127.0.0.1:5174`, đăng nhập và vào **Cảnh báo AI**. Cảnh báo replay hiển thị **Chưa xác định**, biểu đồ tín hiệu và lịch sử gọi dự phòng. Khi camera gắn với hồ sơ, liên hệ dự phòng lấy từ hồ sơ đó. Camera gia đình dùng liên hệ dự phòng trong các hồ sơ của chủ camera. Chủ camera có thể gắn hồ sơ sau khi xác minh được người. Giám sát, tạo cảnh báo và xếp gọi chạy ngay khi backend nhận sự kiện.
5. Từ terminal có khóa nhà cung cấp mô phỏng, gửi phím 1 hoặc phím 0 để thử chuyển sang liên hệ dự phòng. Có thể đặt thời gian chờ ngắn hơn bằng biến `MONITOR_CALL_TIMEOUT`. Trên giao diện, xác nhận bằng phím 1 và thao tác **Tiếp nhận** là hai trạng thái độc lập.

```powershell
$demo = Get-Credential -Message 'Tài khoản chủ camera thử nghiệm'
$login = Invoke-RestMethod 'http://127.0.0.1:8080/api/v1/auth/login' -Method Post `
  -ContentType 'application/json' -Body (@{
    email = $demo.UserName
    password = $demo.GetNetworkCredential().Password
  } | ConvertTo-Json)
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
$alerts = Invoke-RestMethod 'http://127.0.0.1:8080/api/v1/ai-alerts' -Headers $headers
$call = $alerts.calls | Where-Object status -eq 'AWAITING_DIGIT' | Select-Object -First 1
.\scripts\confirm-mock-call.ps1 -CallId $call.id -Digit 1
```

Số Việt Nam dạng nội địa 10 chữ số được chuẩn hóa sang `+84`. Hệ thống chấp nhận số E.164. Mỗi lần thử dùng một số đã đồng ý và chưa được gọi, theo thứ tự ưu tiên và giới hạn cấu hình. Callback mô phỏng xác thực HMAC-SHA256 trên `<callId>:<digit>` bằng khóa riêng. Yêu cầu lặp giữ nguyên kết quả. Luồng gọi đã ghi nhận tiếp tục khi camera hoặc worker mất kết nối.

## Chạy nền với MediaMTX và nhận diện

Khi chạy cấu hình local **S-Healthy Local**, backend tự tạo `MONITOR_KEY` trong `.env` nếu chưa có. Lần đầu, backend chuẩn bị Python 3.12, thư viện worker và Pose Landmarker Lite; tiến trình này cần Internet và `winget` trên Windows nếu máy chưa có Python. Sau đó backend tự chạy một worker cho camera đang bật được lưu gần nhất. Lưu hoặc sửa camera trên web sẽ chuyển worker sang camera đó; không cần nhập `MONITOR_CAMERA_ID` hoặc mở terminal worker riêng. Tắt backend sẽ dừng worker; lần chạy sau backend tự khởi động lại.

Trên Windows native, worker ưu tiên RTSP/TCP từ MediaMTX qua `127.0.0.1:8554`. Bộ giải mã liên tục cập nhật khung hình mới nhất để AI không phải xử lý tuần tự các khung đã xếp hàng. Nếu không mở hoặc không giải mã được RTSP khi kết nối, worker dùng HLS qua proxy Spring Boot. Cấu hình Docker hiện dùng HLS. Khởi động lại MediaMTX và backend để áp dụng cấu hình native. `STREAMING_RTSP_PORT` đổi cổng nội bộ và `STREAMING_MONITOR_TRANSPORT=hls` cho phép dùng riêng HLS.

Worker chỉ được cấp lease cho camera mà backend local đã khởi chạy. Chế độ local dùng một worker cho một camera tại một thời điểm. Với triển khai server khác, tiếp tục cấu hình `MONITOR_CAMERA_ID` và chạy worker riêng theo các bước bên dưới. Dùng `MONITOR_ALLOW_REPLAY=false` cho dịch vụ nền và giới hạn `/api/internal/monitor/` trong mạng nội bộ. Chỉ bật camera cho mục đích được phép và khi những người xuất hiện trong hình đã được thông báo phù hợp.

```powershell
& $py worker/monitor.py live --model "$lab/pose_landmarker_lite.task"
```

### Hàng đợi sự kiện của worker

Worker lưu bản tin FALL và IMMOBILITY vào SQLite trước khi gửi. Tệp mặc định ở `.shealthy-worker/events.sqlite3` theo thư mục làm việc. Đặt `MONITOR_OUTBOX_PATH` hoặc `--outbox` thành đường dẫn ổ đĩa cục bộ ổn định để giữ hàng đợi khi tiến trình khởi động lại. Chỉ cấp quyền đọc/ghi cho tài khoản chạy worker. Trên Windows, thư mục mới kế thừa quyền của thư mục cha. SQLite chứa mã hồ sơ nếu đã nhận diện và tín hiệu tư thế của cảnh báo.

Hàng đợi có giới hạn 512 sự kiện, 32 KiB mỗi bản tin và 24 MiB cho tệp database. SQLite có thể tạo journal tạm khi giao dịch. Worker báo số bản tin chưa gửi quá 24 giờ và giữ chúng để gửi lại. Khi vượt dung lượng hoặc đọc thấy dữ liệu SQLite hỏng, worker báo lỗi và giữ dữ liệu đã commit để người vận hành kiểm tra. Mã xác thực sai làm worker dừng để kiểm tra cấu hình. Lỗi kết nối, lỗi 5xx, 408 và 429 được retry. Bản tin chỉ được xóa sau phản hồi hợp lệ hoặc lỗi HTTP được xác định là từ chối bản tin.

Bản gửi lại sau một lần gửi không có xác nhận hoặc sau khi restart đi vào lịch sử. Backend cũng lưu theo chế độ lịch sử nếu thời điểm phát hiện đã quá 30 giây. Với một sự kiện mới thuộc hai trường hợp này, ứng dụng lưu cảnh báo và thông báo mà không xếp cuộc gọi mới. Chủ camera thấy cảnh báo đến muộn chưa có kết quả ở đầu danh sách dù đã bấm tiếp nhận. Nếu eventId đã được ghi trước khi mất phản hồi, backend giữ kết quả cũ, bao gồm lượt gọi đã xếp.

Để bật nhận diện, cài Playwright, chạy bản frontend ở localhost và đăng ký mẫu trong hồ sơ của chủ camera bằng ảnh đã được đồng ý. Worker mở trang headless cục bộ để chạy đúng `@vladmandic/face-api` 1.7.15 cùng các trọng số của chức năng đăng ký hiện có. Mẫu float32 128 chiều vẫn lưu mã hóa ở backend. Worker gửi vector từ các hộp mặt ghép một-một với điểm đầu đủ tin cậy và đợi hai lần khớp trước khi gắn danh tính. Một track liên tục có thể giữ liên kết khi mặt khuất. Khi mất dấu hoặc hai người giao nhau không thể phân biệt, liên kết bị xóa. Người xem cần cả quyền camera lẫn quyền hồ sơ để đọc tên, link sự cố và lịch sử cuộc gọi.

```powershell
& $py -m pip install -r worker/requirements-face.txt
& $py worker/monitor.py live --model "$lab/pose_landmarker_lite.task" `
  --face-page http://127.0.0.1:5174/monitor-face.html `
  --chromium 'C:\Program Files\Google\Chrome\Application\chrome.exe'
```

Dữ liệu biểu đồ được gửi theo cảnh báo và giới hạn tối đa 160 mẫu. Video phân tích offline có lớp hình người que. Khi xem trực tiếp, trình duyệt xác định các điểm cơ thể từ khung hình đang phát. [Điểm cơ thể, trạng thái worker và cấu hình](../guides/CARE_WEB.md)

## Cấu hình cho nhà cung cấp thật

Chế độ mặc định `MONITOR_VOICE_MODE=mock` cần khóa callback riêng để tạo cuộc gọi mô phỏng. Adapter Twilio dùng cấu hình riêng và callback HTTPS có chữ ký. Với +84, kiểm tra Geo Permissions và dùng số Twilio quốc tế đủ điều kiện. Số Việt Nam làm caller ID có giới hạn theo nhà mạng. [Cấu hình và kiểm thử nhà cung cấp](../guides/CARE_WEB.md) · [Hướng dẫn Twilio cho Việt Nam](https://static1.twilio.com/en-us/guidelines/vn/voice)

## Kết quả thử nghiệm ngày 28/11/2026

| Tập | Chuỗi | Mốc nhãn (giây) | Mốc hệ thống (giây) | Độ trễ so với nhãn |
| --- | --- | ---: | ---: | ---: |
| Hiệu chỉnh | fall-01 | 2,736 | 3,770 | 1,034 giây |
| Hiệu chỉnh | adl-01 | — | Không có | — |
| Giữ riêng | fall-02 | 1,301 | 2,235 | 0,934 giây |
| Giữ riêng | adl-02 | — | Không có | — |

Tập giữ riêng có một clip ngã và một clip sinh hoạt. Kết quả ở cấp clip là 1 phát hiện đúng, 0 bỏ sót, 0 báo nhầm và 1 clip âm tính đúng. Các clip kéo dài vài giây và chỉ đề cập cảnh quay như trong dữ liệu. Mốc nhãn là khung chuyển tiếp đầu tiên của tập dữ liệu. Các con số chưa phản ánh độ trễ mạng, cuộc gọi hoặc hiệu năng ở nhà.

Các test điểm cơ thể tổng hợp đi qua tình huống ngồi nhanh, cúi nhặt đồ, chủ động nằm, nằm rồi cử động, mất track và hai người giao nhau. Kiểm thử ảnh RGB che khuất, màn hình đen, ảnh đứng và mất timestamp liên tục đều cho trạng thái thiếu dữ liệu và không phát cảnh báo. Clip tổng hợp từ ảnh cuối của fall-02 có thay đổi độ sáng nhỏ để mô phỏng luồng còn sống đi qua FALL ở 2,235 giây, rồi IMMOBILITY ở 4,269 giây với ngưỡng thử 1,2 giây. Thử hai hình người ghép cạnh nhau ghi nhận 52 khung hình có hai track và 47 cặp khung liên tiếp giữ được cả hai.

Backend dùng `.\mvnw.cmd -o test`. Có thể chạy riêng `.\mvnw.cmd -o '-Dtest=MonitorIntegrationTest,MonitorMigrationTest' test`. Kiểm thử nâng V9 lên V10 có thể chạy trên một cơ sở dữ liệu PostgreSQL trống chuyên dùng bằng `MONITOR_MIGRATION_TEST_URL`, `MONITOR_MIGRATION_TEST_USER` và `MONITOR_MIGRATION_TEST_PASSWORD`. Để kiểm thử tích hợp trên PostgreSQL, đặt bộ `TEST_DB_*` của dự án trỏ đến một cơ sở dữ liệu thử riêng khác. Giữ hai cơ sở dữ liệu độc lập vì một bộ khởi tạo schema mới trực tiếp và bộ kia nâng từ V9.

Bộ mặc định trên H2 có 65 ca đạt. Hai ca MediaMTX native bật riêng đều đạt với `.\mvnw.cmd -o '-Dtest=MediaMtxNativeTest' '-Dcamera.native-test=true' '-Dcamera.synthetic-test=true' test`. Bốn ca giám sát và nâng schema đạt lại trên PostgreSQL 18.7. `npm.cmd run build` trong `frontend/` hoàn tất TypeScript và Vite. Chrome đã hiển thị biểu đồ từ cảnh báo phát lại, gắn hồ sơ, tạo thông báo chăm sóc, xử lý callback mock phím 1 và thao tác Tiếp nhận. Trang mô hình headless tìm được ba mặt trong ảnh mẫu thử, khoảng cách với mẫu đăng ký 0,162 và cách ứng viên tiếp theo 0,446 theo Euclid.

Worker đạt 9 ca tự động. Kiểm thử live đưa clip fall-02 qua nguồn RTSP mô phỏng có xác thực và MediaMTX native. Worker giải mã HLS và lưu FALL vào Spring Boot sau khi đóng phiên xem. Camera vật lý, độ ổn định dài hạn và cuộc gọi thật chưa được kiểm chứng trong đợt này.

- [Video mẫu có hình người que và biểu đồ](../../target/fall-lab/fall-01-preview-h264.mp4) · [JSON sự kiện fall-01](../../target/fall-lab/final/fall-01.json)
- [Ảnh màn hình cảnh báo và xác nhận cuộc gọi mô phỏng](../../target/fall-lab/alert-screen.png) · [Log worker live](../../target/fall-lab/native-worker-verified.log)
- [Maven H2](../../target/fall-lab/maven-final.log) · [Maven PostgreSQL](../../target/fall-lab/maven-monitor-postgres.log) · [Build frontend](../../target/fall-lab/frontend-build-final.log)

## Tệp triển khai

- Backend mới gồm `camera/CameraMonitorLease.java`, `monitor/{MonitorAlerts,MonitorController,MonitorDtos,MonitorVoice,MonitorWorkerController}.java` và migration `V10__camera_monitoring_alerts.sql`. Các tệp đã cập nhật gồm `CameraService.java`, `CameraStreamingService.java`, `SecurityConfig.java`, `IncidentService.java` và `application.properties`.
- Web mới gồm `AiAlerts.tsx`, `MonitorToggle.tsx`, `ai-alerts.css`, `monitorFace.ts` và `monitor-face.html`. Điểm tích hợp gồm `Dashboard.tsx`, `CameraPanel.tsx`, `api.ts` và `vite.config.ts`.
- Thư mục `worker/` gồm `monitor.py`, `integrations/monitor_api.py`, `monitor_rules.py`, `monitor_video.py`, hai tệp requirements, cấu hình UR demo, `test_monitor.py` và ba lệnh kiểm thử video `verify_video_*.py`.
- Kiểm thử backend gồm `MonitorIntegrationTest.java` và `MonitorMigrationTest.java`. Lệnh mô phỏng phím bấm nằm ở `scripts/confirm-mock-call.ps1`. Tài liệu được cập nhật ở README gốc, README frontend, `docs/features/CORE_MONITORING.md` và tài liệu này. `.gitignore` bỏ qua cache Python.

