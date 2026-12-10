package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.profile.ProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.net.*;
import java.util.*;
import static com.app_theo_doi_suc_khoe.camera.CameraDtos.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CameraService {
    private final CameraRepository cameras;
    private final ProfileService profiles;
    private final CameraSecretCipher cipher;
    private final org.springframework.jdbc.core.JdbcTemplate streamingDb;

    public List<CameraResponse> list(UUID ownerId, UUID profileId) {
        if (profileId != null) profiles.requireOwned(ownerId, profileId);
        List<Camera> found = profileId == null ? cameras.findByOwnerIdOrderByCreatedAtDesc(ownerId)
                : cameras.findByOwnerIdAndProfileIdOrderByCreatedAtDesc(ownerId, profileId);
        return found.stream().map(CameraResponse::from).toList();
    }

    public CameraResponse get(UUID ownerId, UUID cameraId) { return CameraResponse.from(requireOwned(ownerId, cameraId)); }

    @Transactional
    public CameraResponse create(UUID ownerId, CameraRequest request) {
        if (request.profileId() != null) profiles.requireOwned(ownerId, request.profileId());
        Camera camera = new Camera();
        camera.setOwnerId(ownerId);
        apply(camera, request);
        return CameraResponse.from(cameras.saveAndFlush(camera));
    }

    @Transactional
    public CameraResponse update(UUID ownerId, UUID cameraId, CameraRequest request) {
        Camera camera = cameras.lockById(cameraId).filter(c -> c.getOwnerId().equals(ownerId)).orElseThrow(ApiException::notFound);
        if (request.profileId() != null) profiles.requireOwned(ownerId, request.profileId());
        if (!Objects.equals(camera.getProfileId(), request.profileId()) && request.profileId() != null) {
            streamingDb.update("DELETE FROM camera_view_grants WHERE camera_id=?",cameraId);
        }
        streamingDb.update("UPDATE camera_stream_sessions SET ended_at=CURRENT_TIMESTAMP WHERE camera_id=? AND ended_at IS NULL",cameraId);
        streamingDb.update("""
                UPDATE cameras SET connection_status='NOT_CONNECTED', last_checked_at=NULL, connection_error=NULL,
                    monitor_lease=NULL, monitor_until=NULL WHERE id=?
                """, cameraId);
        apply(camera, request);
        return CameraResponse.from(cameras.saveAndFlush(camera));
    }

    @Transactional
    public void delete(UUID ownerId, UUID cameraId) {
        cameras.delete(cameras.lockById(cameraId).filter(c -> c.getOwnerId().equals(ownerId)).orElseThrow(ApiException::notFound));
    }

    private Camera requireOwned(UUID ownerId, UUID cameraId) {
        return cameras.findByIdAndOwnerId(cameraId, ownerId).orElseThrow(ApiException::notFound);
    }

    private void apply(Camera camera, CameraRequest request) {
        String url = request.streamUrl().strip();
        try {
            URI uri = new URI(url);
            if (!("rtsp".equalsIgnoreCase(uri.getScheme()) || "rtsps".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getFragment() != null
                    || uri.getPort() > 65535 || uri.getPort() == 0)
                throw new URISyntaxException("", "Invalid RTSP source");
            url = uri.toASCIIString();
            if (url.length() > 2048)
                throw ApiException.badRequest("URL camera sau khi mã hóa ký tự không được vượt quá 2048 ký tự.");
        } catch (URISyntaxException e) {
            throw ApiException.badRequest("Dùng URL rtsp:// hoặc rtsps:// hợp lệ, không nhúng tài khoản/mật khẩu trong URL.");
        }
        boolean hasUsername = request.username() != null && !request.username().isBlank();
        boolean hasPassword = request.password() != null && !request.password().isEmpty();
        if (hasUsername != hasPassword)
            throw ApiException.badRequest("Tên đăng nhập và mật khẩu camera phải được cung cấp cùng nhau.");
        camera.setProfileId(request.profileId());
        camera.setName(request.name().strip());
        camera.setStreamUrlEncrypted(cipher.encrypt(url, camera.getId() + ":url"));
        camera.setUsernameEncrypted(cipher.encrypt(hasUsername ? request.username() : null, camera.getId() + ":username"));
        camera.setPasswordEncrypted(cipher.encrypt(hasPassword ? request.password() : null, camera.getId() + ":password"));
        camera.setEnabled(request.enabled());
        camera.setStatus(request.enabled() ? Camera.Status.NOT_CONNECTED : Camera.Status.DISABLED);
    }
}
