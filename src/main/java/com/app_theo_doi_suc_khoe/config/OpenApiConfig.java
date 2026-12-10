package com.app_theo_doi_suc_khoe.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI sHealthyOpenApi(CareFeatures features) {
        return new OpenAPI()
                .info(new Info().title("S-Healthy API").version("v1")
                        .description("API dành cho gia đình theo dõi sức khỏe người thân lớn tuổi: hồ sơ, chia sẻ người thân, "
                                + "nhật ký gia đình, SOS và thông báo trong ứng dụng. Camera hiện mới lưu cấu hình; "
                                + "Đã có hồ sơ sức khỏe, bệnh án, chỉ số, tổng hợp ngày, sự cố và nhắc thuốc/tái khám. "
                                + "Chưa có video, AI hoặc push tới thiết bị. "
                                + (features.institutionalCareEnabled()
                                    ? "Đang bật phần mở rộng phân ca và bàn giao cho cơ sở chăm sóc. "
                                    : "Chế độ gia đình: phân ca và bàn giao đang tắt. ")
                                + "Đăng ký, đăng nhập để nhận accessToken, "
                                + "sau đó bấm Authorize và dán token để thử các API cần xác thực. "
                                + "Các thao tác tạo, sửa, xóa tác động trực tiếp đến database đang kết nối."))
                .components(new Components().addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("opaque")
                        .description("Dán accessToken trả về từ POST /api/v1/auth/login, không thêm tiền tố Bearer. "
                                + "Token hết hạn sau 12 giờ theo cấu hình hiện tại; đăng xuất sẽ thu hồi token.")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
