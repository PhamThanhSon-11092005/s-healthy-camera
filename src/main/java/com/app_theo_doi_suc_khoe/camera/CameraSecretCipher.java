package com.app_theo_doi_suc_khoe.camera;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@Component
public class CameraSecretCipher {
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public CameraSecretCipher(@Value("${app.camera.encryption-key}") String configuredKey) {
        byte[] bytes;
        try { bytes = Base64.getDecoder().decode(configuredKey); }
        catch (IllegalArgumentException e) { throw new IllegalStateException("CAMERA_ENCRYPTION_KEY must be Base64."); }
        if (bytes.length != 32) throw new IllegalStateException("CAMERA_ENCRYPTION_KEY must decode to exactly 32 bytes.");
        key = new SecretKeySpec(bytes, "AES");
    }

    // Bind each ciphertext to its camera and field to prevent swapping encrypted DB values.
    public String encrypt(String value, String context) {
        if (value == null) return null;
        try {
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, nonce));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] output = Arrays.copyOf(nonce, nonce.length + encrypted.length);
            System.arraycopy(encrypted, 0, output, nonce.length, encrypted.length);
            return "v1:" + Base64.getEncoder().encodeToString(output);
        } catch (GeneralSecurityException e) { throw new IllegalStateException("Cannot encrypt camera configuration.", e); }
    }

    // For a future authenticated video worker only; never expose decryption through a public API.
    public String decrypt(String value, String context) {
        if (value == null) return null;
        try {
            if (!value.startsWith("v1:")) throw new IllegalArgumentException();
            byte[] bytes = Base64.getDecoder().decode(value.substring(3));
            if (bytes.length < 28) throw new IllegalArgumentException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Arrays.copyOf(bytes, 12)));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(bytes, 12, bytes.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Cannot decrypt camera configuration.");
        }
    }
}
