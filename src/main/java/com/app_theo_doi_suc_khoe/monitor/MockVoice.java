package com.app_theo_doi_suc_khoe.monitor;

import com.app_theo_doi_suc_khoe.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

@Component
class MockVoice implements VoiceProvider {
    @Value("${app.monitor.mock-callback-key:}") private String secret;

    @Override public String name() { return "mock"; }
    @Override public String initialState() { return "MOCK"; }
    @Override public boolean configured() { return secret.length() >= 32; }
    @Override public boolean allows(String eventKind) { return true; }

    void verify(UUID id, String digit, String signature) {
        if (digit == null || !digit.matches("[0-9]") || signature == null || !signature.matches("[0-9a-f]{64}")) {
            throw unauthorized();
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), mac.getAlgorithm()));
            byte[] expected = mac.doFinal((id + ":" + digit).getBytes(StandardCharsets.UTF_8));
            if (!MessageDigest.isEqual(expected, HexFormat.of().parseHex(signature))) throw unauthorized();
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
    }

    private static ApiException unauthorized() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Invalid mock callback.");
    }
}

