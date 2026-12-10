package com.app_theo_doi_suc_khoe.notification;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/browser-push")
@RequiredArgsConstructor
class BrowserPushController {
    private final BrowserPush push;
    record Subscription(@NotBlank @Size(max=1800) String endpoint) {
        @Override public String toString() { return "Subscription[redacted]"; }
    }

    @GetMapping
    BrowserPush.Settings settings(@AuthenticationPrincipal AccountPrincipal account) { return push.settings(account); }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(@AuthenticationPrincipal AccountPrincipal account, @Valid @RequestBody Subscription request) {
        push.register(account, request.endpoint());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unsubscribe(@AuthenticationPrincipal AccountPrincipal account) { push.unsubscribe(account); }
}

