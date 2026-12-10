package com.app_theo_doi_suc_khoe.profile;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.*;
import static com.app_theo_doi_suc_khoe.profile.ProfileDtos.*;

@RestController
@Tag(name = "Hồ sơ người thân, địa chỉ và liên hệ")
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class ProfileController {
    private final ProfileService service;

    @GetMapping
    List<ProfileResponse> list(@AuthenticationPrincipal AccountPrincipal user) { return service.list(user.userId()); }

    @PostMapping
    ResponseEntity<ProfileResponse> create(@AuthenticationPrincipal AccountPrincipal user,
                                            @Valid @RequestBody ProfileRequest request) {
        ProfileResponse result = service.create(user.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/profiles/" + result.id())).body(result);
    }

    @GetMapping("/{id}")
    ProfileResponse get(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        return service.get(user.userId(), id);
    }

    @PutMapping("/{id}")
    ProfileResponse update(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id,
                           @Valid @RequestBody ProfileRequest request) {
        return service.update(user.userId(), id, request);
    }

    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) { service.delete(user.userId(), id); }

    @GetMapping("/{id}/address")
    AddressResponse address(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        return service.getAddress(user.userId(), id);
    }

    @PutMapping("/{id}/address")
    AddressResponse putAddress(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id,
                               @Valid @RequestBody AddressRequest request) {
        return service.putAddress(user.userId(), id, request);
    }

    @DeleteMapping("/{id}/address") @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAddress(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        service.deleteAddress(user.userId(), id);
    }

    @GetMapping("/{id}/emergency-contacts")
    List<ContactResponse> contacts(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id) {
        return service.listContacts(user.userId(), id);
    }

    @PostMapping("/{id}/emergency-contacts")
    ResponseEntity<ContactResponse> createContact(@AuthenticationPrincipal AccountPrincipal user,
            @PathVariable UUID id, @Valid @RequestBody ContactRequest request) {
        ContactResponse result = service.createContact(user.userId(), id, request);
        return ResponseEntity.created(URI.create("/api/v1/profiles/" + id + "/emergency-contacts/" + result.id())).body(result);
    }

    @PutMapping("/{id}/emergency-contacts/{contactId}")
    ContactResponse updateContact(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id,
            @PathVariable UUID contactId, @Valid @RequestBody ContactRequest request) {
        return service.updateContact(user.userId(), id, contactId, request);
    }

    @GetMapping("/{id}/emergency-contacts/{contactId}")
    ContactResponse getContact(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id,
                               @PathVariable UUID contactId) {
        return service.getContact(user.userId(), id, contactId);
    }

    @DeleteMapping("/{id}/emergency-contacts/{contactId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteContact(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID id, @PathVariable UUID contactId) {
        service.deleteContact(user.userId(), id, contactId);
    }
}
