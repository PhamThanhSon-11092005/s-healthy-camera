# S-Healthy — Phạm vi bản dành cho gia đình

> **Cập nhật bốn module:** đã có hồ sơ sức khỏe/tệp bệnh án, chỉ số, tổng hợp nhật ký, sự cố, nhắc thuốc và tái khám. API hiện hành và quy tắc chi tiết: [HEALTH_MODULES.md](HEALTH_MODULES.md); bằng chứng kiểm thử: [IMPLEMENTATION_REPORT.md](../reports/IMPLEMENTATION_REPORT.md). Camera/AI, frontend và push thiết bị chưa có.


**Phạm vi đã được chủ dự án xác nhận ngày 08/11/2026.** Tài liệu này là mốc tham chiếu về sản phẩm cho giai đoạn gia đình. Trạng thái triển khai đối chiếu với mã hiện tại; yêu cầu tương lai không được hiểu là API hoặc chức năng đã chạy.

## 1. Mục tiêu và đối tượng

S-Healthy giúp con cháu và người thân trong gia đình theo dõi sức khỏe, quan sát tình trạng và nhận cảnh báo về người thân lớn tuổi khi không ở cạnh họ.

Bản gia đình tập trung vào người lớn tuổi. Chăm sóc trẻ em là hướng mở rộng về sau. Phân ca, bàn giao và quản lý nhân viên chăm sóc thuộc giai đoạn bệnh viện/viện dưỡng lão, thực hiện sau khi hoàn thành bản gia đình. Nhật ký sinh hoạt đơn giản vẫn thuộc bản gia đình.

Tên thư mục, package và enum nhóm tuổi vẫn giữ theo mã hiện có. Đợt code đầu đã thêm chế độ gia đình mặc định: tắt API phân ca/bàn giao, bỏ điều kiện ca trực khi thu hồi quyền và lọc thông báo module mở rộng khỏi danh sách. Đã có tổng hợp ngày và bốn module sức khỏe; quyền video vẫn chưa có.

## 2. Các vai trò trong gia đình

- **Người thân quản lý hồ sơ:** tạo hồ sơ người lớn tuổi, quản lý thông tin sức khỏe, camera và quyền chia sẻ.
- **Người thân được chia sẻ:** theo dõi hồ sơ trong phạm vi được cấp, cập nhật nhật ký, nhận cảnh báo và xác nhận tiếp nhận.
- **Người lớn tuổi được theo dõi:** là đối tượng của hồ sơ; không bắt buộc tự vận hành ứng dụng hay có tài khoản trong luồng nền tảng hiện có.

Quan hệ trong gia đình khác với một ca trực chuyên nghiệp. Luồng sử dụng gia đình không yêu cầu phân ca, nhận ca hoặc bàn giao. Xác nhận tiếp nhận cảnh báo/SOS là để gia đình biết ai đang kiểm tra tình hình, không phải bàn giao giữa các ca.

## 3. Chức năng và khoảng cách triển khai

| Chức năng bản gia đình | Yêu cầu đã chốt | Trạng thái mã hiện tại |
|---|---|---|
| Tài khoản và người thân | Đăng nhập, quản lý hồ sơ, chia sẻ cho người thân | Có API tài khoản và chia sẻ trực tiếp bằng email; chưa có giao diện gia đình |
| Hồ sơ người lớn tuổi | Thông tin cá nhân, địa chỉ, liên hệ, bệnh nền và tiền sử | Có bệnh nền, tiền sử và dị ứng có cấu trúc qua module medical |
| Hồ sơ bệnh án | Nhập thông tin và lưu hồ sơ bệnh án làm ngữ cảnh theo dõi | Có CRUD metadata và upload/tải xuống có quyền PDF/PNG/JPEG |
| Chỉ số sức khỏe | Nhập huyết áp, nhịp tim, nhiệt độ và xem lịch sử | Có CRUD, lọc/phân trang và biểu đồ tổng hợp |
| Quan sát camera | Người thân xem trực tiếp camera của hồ sơ được phép | Mới lưu cấu hình RTSP/RTSPS; chưa có video và quyền xem cho thành viên |
| Phát hiện bất thường | Phát hiện dấu hiệu té ngã, bất động, nghi ngờ mất ý thức và cảnh báo | Chưa có AI, sự kiện camera hay bộ đánh giá phát hiện |
| Ngữ cảnh sức khỏe | Đối chiếu sự kiện quan sát với bệnh nền/tiền sử để hỗ trợ đánh giá mức ưu tiên cảnh báo | Chưa có xử lý kết hợp sự kiện và hồ sơ sức khỏe |
| Nhật ký gia đình | Tóm tắt sinh hoạt, giấc ngủ, tình trạng mỗi ngày | Có bản ghi theo nhóm và API tổng hợp ngày/múi giờ từ dữ liệu thật |
| Chi tiết sự cố | Ghi rõ diễn biến khi té ngã/sự cố và phản hồi của gia đình | Có sự cố, trạng thái/lịch sử, liên kết SOS và tài liệu bằng chứng có quyền |
| SOS | Chủ động yêu cầu hỗ trợ, người thân xác nhận tiếp nhận | Có API SOS và thông báo lưu trong database; chưa có nút phần cứng |
| Nhắc thuốc/tái khám | Đặt lịch và gửi thông báo tới điện thoại thông minh hoặc máy tính | Có lịch, scheduler và xác nhận; thông báo database, chưa đăng ký thiết bị/push |
| Thông báo/cảnh báo | Người thân nhận thông báo và biết ai đã tiếp nhận | Có thông báo SOS/sự cố/nhắc lịch trong database; chưa push nền hoặc cảnh báo AI |

Chỉ số sức khỏe, bệnh án, nhật ký/sự cố và lịch nhắc đã có backend theo đợt bốn module. Camera/AI và push tới thiết bị vẫn là phần cần hoàn thành của bản gia đình, không chuyển sang bản cơ sở chăm sóc.

## 4. Hồ sơ sức khỏe và chỉ số nhập thủ công

Hồ sơ mục tiêu gồm thông tin cá nhân, bệnh nền, tiền sử bệnh và thông tin bệnh án do người thân cung cấp. Cần ghi nhận nguồn thông tin, thời điểm và người cập nhật để tránh nhầm dữ liệu cũ với tình trạng hiện tại.

Chỉ số đã có loại, giá trị/đơn vị, thời điểm đo, người nhập/sửa. Huyết áp có hai giá trị trong một lần đo; nhịp tim/nhiệt độ một giá trị. Validation kỹ thuật, quyền sửa/xóa và API biểu đồ được mô tả tại HEALTH_MODULES.md, không dùng như ngưỡng chẩn đoán.

Camera quan sát hành vi/tư thế; yêu cầu này không bao gồm đo huyết áp, nhịp tim hoặc nhiệt độ từ hình ảnh. Chưa chốt tích hợp cảm biến hay thiết bị đo tự động. Việc nhập/tải hồ sơ bệnh án không mặc nhiên bao gồm OCR hoặc AI đọc và trích xuất tài liệu.

Tệp bệnh án nhận PDF/PNG/JPG/JPEG tối đa 10 MB, lưu trong kho riêng và tải xuống qua API có quyền. Không tự trích xuất nội dung, chưa OCR/quét mã độc; chính sách lưu trữ vận hành dài hạn còn cần thống nhất.

## 5. Quan sát camera và cảnh báo bất thường

### 5.1. Phạm vi quan sát

Người thân cần xem camera được cấp quyền. Hệ thống hướng tới nhận diện dấu hiệu quan sát được, ưu tiên té ngã đột ngột và nằm bất động/nghi ngờ mất ý thức. Các bất thường khác chỉ được bổ sung khi có định nghĩa, dữ liệu và tiêu chí đánh giá cụ thể; không cam kết phát hiện mọi tình huống qua camera.

Mỗi sự kiện cần giữ thông tin quan sát, camera/hồ sơ liên quan, thời điểm và bằng chứng nếu có. Kết quả máy phát hiện và phản hồi xác minh của người thân cần được phân biệt.

Liên kết một camera với hồ sơ chưa chứng minh mọi người trong khung hình đều là người được theo dõi. Cách xử lý nhiều người, che khuất và không xác định được người cần nằm trong thiết kế/đánh giá camera.

### 5.2. Sử dụng tiền sử bệnh làm ngữ cảnh

Luồng mục tiêu: **quan sát dấu hiệu → tạo sự kiện nghi ngờ → bổ sung bệnh nền/tiền sử có liên quan → gửi cảnh báo để gia đình kiểm tra → ghi phản hồi và kết quả xử lý**.

Ví dụ nội dung cảnh báo sản phẩm: “Phát hiện dấu hiệu ngã hoặc bất động tại phòng khách lúc 09:15. Hồ sơ có ghi nhận tiền sử đột quỵ. Người thân cần kiểm tra tình trạng.” Đây là mẫu mô tả yêu cầu giao diện, không phải kết quả mô hình hoặc chẩn đoán y khoa đã được xác minh.

Hệ thống không tự kết luận nguyên nhân là đột quỵ/ngất do bệnh chỉ từ hình ảnh và bệnh sử. Bệnh án là ngữ cảnh để hỗ trợ đánh giá mức ưu tiên; quy tắc ưu tiên/ngưỡng cụ thể phải được thiết kế và đánh giá riêng. Không tự suy ra ngưỡng chỉ số, kê đơn hoặc thay đổi liều thuốc từ tiền sử bệnh.

### 5.3. Theo dõi phản hồi

Cần ghi nhận ai tiếp nhận, thời điểm tiếp nhận, ghi chú xác minh, tình trạng báo nhầm nếu có và kết quả xử lý. Một người mở thông báo chưa tương đương đã tiếp nhận, và tiếp nhận chưa tương đương đã xử lý xong.

Sự cố hiện dùng OPEN → ACKNOWLEDGED → IN_PROGRESS → RESOLVED → CLOSED, lịch sử và kết quả xử lý. SOS vẫn dùng OPEN/ACKNOWLEDGED riêng; không coi tiếp nhận là giải quyết xong. Entry point SYSTEM chỉ nội bộ, chưa có worker AI.

## 6. Nhật ký gia đình

### 6.1. Ngày sinh hoạt bình thường

Chỉ cần tóm tắt việc sinh hoạt, giấc ngủ và tình trạng hằng ngày, ví dụ: “Ăn uống bình thường, ngủ trưa khoảng một giờ, buổi chiều đi lại trong nhà, gia đình chưa ghi nhận bất thường.” Nhật ký không yêu cầu ghi nhận công việc theo ca.

Bản gia đình cần cách nhập/xem tóm tắt theo ngày, cho biết ai cập nhật và lúc nào. Nhật ký có thể do người thân nhập; chưa cam kết tự đo thời lượng ngủ hoặc tự tạo tóm tắt từ camera. Hệ thống không được mặc định ngày không có cảnh báo là ngày đã xác nhận an toàn.

API nhật ký giữ các nhóm cũ; daily-summary tổng hợp theo ngày/múi giờ, trả nhóm bản ghi, người tạo và hasData. Chưa tự đo giấc ngủ hoặc tạo văn bản suy diễn từ camera.

### 6.2. Khi có té ngã hoặc sự cố

Bản ghi chi tiết mục tiêu gồm:

- Hồ sơ, thời điểm/vị trí và nguồn ghi nhận: người thân hoặc sự kiện camera.
- Dấu hiệu quan sát được và diễn biến; tách nội dung máy suy đoán với xác minh của người thân.
- Ảnh/video hoặc liên kết bằng chứng nếu đã có và được cấp quyền truy cập.
- Người tiếp nhận, thời điểm phản hồi, hành động đã thực hiện và tình trạng sau xử lý.
- Liên kết cảnh báo/SOS liên quan để tránh mất ngữ cảnh.

Đã có API sự cố, lịch sử trạng thái và liên kết tài liệu cùng hồ sơ. Ghi chú nhật ký đơn thuần vẫn không tự tạo cảnh báo.

## 7. Nhắc uống thuốc và tái khám

Người thân nhập lịch thuốc/tái khám theo thông tin đã có, chọn thời gian, người nhận và thiết bị/kênh nhận phù hợp. Lịch thuốc cần thể hiện nội dung đã nhập; lịch tái khám cần thể hiện thời gian, địa điểm và ghi chú khi có.

Yêu cầu là thông báo tới **điện thoại thông minh hoặc máy tính**, gồm khả năng nhận ngoài màn hình ứng dụng khi nền tảng cho phép và người dùng cấp quyền. Công nghệ cụ thể như web push hay push ứng dụng di động chưa được chốt. Không mặc định email, SMS hoặc cuộc gọi thuộc phạm vi đã xác nhận.

Cần phân biệt lịch đã đến hạn, thông báo database và xác nhận người dùng. “Đã xem thông báo” không có nghĩa “đã uống thuốc”. Không tự xác nhận từ camera. Hiện đã có lịch ngày/tuần theo ZoneId, PENDING/TAKEN/SKIPPED/NOT_TAKEN, cursor lưu bền, xử lý lại và chống trùng; chưa có kết quả gửi push thiết bị.

## 8. Quyền truy cập và dữ liệu gia đình

Chủ hồ sơ quản lý chia sẻ. Thành viên chỉ truy cập hồ sơ và dữ liệu được cấp quyền; quyền xem camera phải được bổ sung và kiểm tra cả ở dịch vụ video, không chỉ trên giao diện.

**Hiện tại:** thành viên được xem hồ sơ/địa chỉ/liên hệ, cùng sửa nhật ký và xử lý SOS; cấu hình camera chỉ dành cho chủ tài khoản. Quyền chi tiết của bốn module đã được triển khai và mô tả tại HEALTH_MODULES.md; owner quản lý bệnh án/lịch, thành viên đọc và có quyền nhập chỉ số/tiếp nhận sự cố/xác nhận dùng thuốc theo quy tắc từng loại. Đổi tên vai trò hiển thị không tự thay đổi `OWNER`/`CAREGIVER` đang có.

Ảnh/video trong nhà và bệnh án cần có phạm vi truy cập, chính sách lưu/xóa và quyết định về sự đồng ý của người được theo dõi trong thiết kế. Chưa chốt thời hạn lưu hoặc ghi hình liên tục. Tài liệu bệnh án có hàng đợi xóa tệp và bù upload rollback; video tương lai chưa có chính sách/lưu trữ triển khai.

## 9. Luồng sử dụng mục tiêu

1. Người thân đăng ký/đăng nhập, tạo hồ sơ người lớn tuổi và liên hệ hỗ trợ.
2. Nhập thông tin sức khỏe, tiền sử, bệnh án và chỉ số đã đo.
3. Chia sẻ cho người thân khác, thiết lập camera và quyền quan sát.
4. Xem tình trạng, ghi tóm tắt ngày và nhận nhắc thuốc/tái khám.
5. Khi người dùng tạo SOS hoặc camera phát hiện dấu hiệu bất thường, hệ thống thông báo tới người thân được cấu hình.
6. Người thân kiểm tra, xác nhận tiếp nhận, ghi diễn biến/cách xử lý; sự cố được lưu chi tiết cùng nhật ký ngày.

Đây là luồng đích cần xây; hiện chưa thể demo toàn bộ bằng API. Luồng thử nền tảng nằm trong [hướng dẫn Swagger](../api/SWAGGER.md) và [HTTP gia đình](../api/http/family-workflows.http).

## 10. Tiêu chí kiểm tra bản gia đình

- Người thân quản lý và chia sẻ hồ sơ; người ngoài phạm vi không đọc được dữ liệu.
- Ghi/xem được tóm tắt sinh hoạt, giấc ngủ và tình trạng theo ngày; sự cố có chi tiết và phản hồi.
- Chỉ số/bệnh án có nguồn, thời điểm, người cập nhật và kiểm soát truy cập.
- Camera có luồng xem thật, kiểm tra quyền xem và trạng thái mất kết nối; không nhầm `NOT_CONNECTED` hiện tại với đang theo dõi.
- Phát hiện bất thường được đánh giá bằng tình huống thử đã định nghĩa, có ghi nhận bỏ sót/báo nhầm. Chưa đặt tỷ lệ chính xác trước khi có dữ liệu thử.
- Cảnh báo có nội dung quan sát, ngữ cảnh sức khỏe khi có, người nhận và thông tin tiếp nhận; không xuất kết luận bệnh tự động.
- Nhắc thuốc/tái khám gửi được trên thiết bị mục tiêu đã chọn; kiểm tra quyền thông báo, múi giờ, gửi trùng và tình huống mất mạng.
- Luồng gia đình không bắt buộc dùng phân ca/bàn giao.

## 11. Thứ tự công việc đề xuất

Các bước dưới đây phục vụ bản gia đình. Đợt đầu được chủ dự án cho phép gồm chuyển chế độ, thu hồi quyền, lọc thông báo, mô tả Swagger và kiểm thử. Các chức năng mới còn lại cần được trình bày và xác nhận trước khi sửa code:

1. Đã tách API phân ca/bàn giao bằng cờ mặc định false, điều chỉnh quyền, thông báo và Swagger; đã bổ sung tổng hợp nhật ký và sự cố trong đợt bốn module.
2. Đã có backend hồ sơ sức khỏe, bệnh án, chỉ số và lịch nhắc; cơ chế push tới thiết bị vẫn cần xây.
3. Hoàn thành luồng camera thật, cấp quyền xem, trạng thái kết nối và giao diện quan sát.
4. Tích hợp phát hiện bất thường, ngữ cảnh sức khỏe, ghi sự cố/bằng chứng và phản hồi cảnh báo; đánh giá bằng tình huống thử.
5. Kiểm thử luồng gia đình trọn vẹn trên điện thoại/máy tính và hoàn thiện triển khai.
6. Sau khi hoàn thành bản gia đình, mới mở rộng phân ca, bàn giao và quản lý cho bệnh viện/viện dưỡng lão.

Trước khi thay đổi code, cần trình bày rõ API, dữ liệu, quyền, giao diện và cách xử lý các module cũ để chủ dự án xác nhận. Không xóa migration/bảng/dữ liệu cũ chỉ dựa vào việc phân ca được chuyển giai đoạn.

## 12. Tài liệu liên quan

- [Tổng hợp dự án và hiện trạng kỹ thuật](../architecture/PROJECT_SUMMARY.md).
- [API nền tảng đang có](../api/API.md).
- [API gia đình và phần phân ca/bàn giao hiện có](../api/CARE_WORKFLOWS.md).
- [Thiết kế camera và cảnh báo gia đình](CAMERA.md).
- [Thử API hiện tại bằng Swagger](../api/SWAGGER.md).
