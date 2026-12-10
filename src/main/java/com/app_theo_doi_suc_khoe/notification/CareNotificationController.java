package com.app_theo_doi_suc_khoe.notification;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import com.app_theo_doi_suc_khoe.common.HistoryPage;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.notification.CareNotificationService.NotificationResponse;

@RestController
@Tag(name = "Thông báo", description = "Thông báo trong ứng dụng cho người nhận; chế độ gia đình lọc thông báo ca/bàn giao, chưa có push nền.")
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class CareNotificationController {
    private final CareNotificationService service;

    @GetMapping
    HistoryPage<NotificationResponse> list(@AuthenticationPrincipal AccountPrincipal user,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(user.userId(), unreadOnly, page, size);
    }

    @PutMapping("/{id}/read")
    NotificationResponse read(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        return service.markRead(user.userId(), id);
    }
}
