package com.app_theo_doi_suc_khoe.profile;

import jakarta.validation.constraints.*;
import java.time.*;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.profile.CareProfile.*;

public final class ProfileDtos {
    private ProfileDtos() { }

    public record ProfileRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotNull @PastOrPresent LocalDate dateOfBirth,
            @NotNull AgeGroup ageGroup,
            @NotNull Gender gender,
            @Size(max = 2000) String medicalNotes) { }

    public record ProfileResponse(UUID id, UUID ownerAccountId, String fullName, LocalDate dateOfBirth, AgeGroup ageGroup,
                                  Gender gender, String medicalNotes, Instant createdAt, Instant updatedAt) {
        static ProfileResponse from(CareProfile p) {
            return new ProfileResponse(p.getId(), p.getOwnerId(), p.getFullName(), p.getDateOfBirth(), p.getAgeGroup(),
                    p.getGender(), p.getMedicalNotes(), p.getCreatedAt(), p.getUpdatedAt());
        }
    }

    public record AddressRequest(
            @NotBlank @Size(max = 300) String addressLine,
            @NotBlank @Size(max = 120) String ward,
            @NotBlank @Size(max = 120) String province,
            @NotBlank @Pattern(regexp = "[A-Za-z]{2}") String countryCode,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude) { }

    public record AddressResponse(UUID id, UUID profileId, String addressLine, String ward, String province,
                                  String countryCode, Double latitude, Double longitude) {
        static AddressResponse from(MonitoringAddress a) {
            return new AddressResponse(a.getId(), a.getProfileId(), a.getAddressLine(), a.getWard(),
                    a.getProvince(), a.getCountryCode(), a.getLatitude(), a.getLongitude());
        }
    }

    public record ContactRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Size(max = 30) @Pattern(regexp = "\\+?[0-9][0-9 .()\\-]{6,24}") String phone,
            @NotBlank @Size(max = 80) String relationship,
            @NotNull @Min(1) @Max(100) Integer priority, Boolean voiceConsent, Boolean cameraFallback) { }

    public record ContactResponse(UUID id, UUID profileId, String fullName, String phone,
                                  String relationship, int priority, boolean voiceConsent, boolean cameraFallback) {
        static ContactResponse from(EmergencyContact c) {
            return new ContactResponse(c.getId(), c.getProfileId(), c.getFullName(), c.getPhone(),
                    c.getRelationship(), c.getPriority(), c.isVoiceConsent(), c.isCameraFallback());
        }
    }
}
