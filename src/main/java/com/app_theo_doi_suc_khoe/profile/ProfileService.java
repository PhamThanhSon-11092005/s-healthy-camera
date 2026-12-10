package com.app_theo_doi_suc_khoe.profile;

import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.app_theo_doi_suc_khoe.profile.ProfileDtos.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileService {
    private final CareProfileRepository profiles;
    private final MonitoringAddressRepository addresses;
    private final EmergencyContactRepository contacts;
    private final ProfileAccessService access;
    private final com.app_theo_doi_suc_khoe.medical.document.MedicalDocumentService medicalDocuments;

    public CareProfile requireOwned(UUID ownerId, UUID profileId) {
        return profiles.findByIdAndOwnerId(profileId, ownerId).orElseThrow(ApiException::notFound);
    }

    public List<ProfileResponse> list(UUID ownerId) {
        return profiles.findAccessible(ownerId).stream().map(ProfileResponse::from).toList();
    }

    public ProfileResponse get(UUID ownerId, UUID profileId) {
        return ProfileResponse.from(access.requireAccessible(ownerId, profileId));
    }

    @Transactional
    public ProfileResponse create(UUID ownerId, ProfileRequest request) {
        CareProfile profile = new CareProfile();
        profile.setOwnerId(ownerId);
        apply(profile, request);
        return ProfileResponse.from(profiles.saveAndFlush(profile));
    }

    @Transactional
    public ProfileResponse update(UUID ownerId, UUID profileId, ProfileRequest request) {
        CareProfile profile = requireOwned(ownerId, profileId);
        apply(profile, request);
        return ProfileResponse.from(profiles.saveAndFlush(profile));
    }

    @Transactional
    public void delete(UUID ownerId, UUID profileId) { access.lockOwned(ownerId, profileId); medicalDocuments.queueProfileDeletion(profileId); profiles.delete(requireOwned(ownerId, profileId)); }

    public AddressResponse getAddress(UUID ownerId, UUID profileId) {
        access.requireAccessible(ownerId, profileId);
        return AddressResponse.from(addresses.findByProfileId(profileId).orElseThrow(ApiException::notFound));
    }

    @Transactional
    public AddressResponse putAddress(UUID ownerId, UUID profileId, AddressRequest request) {
        requireOwned(ownerId, profileId);
        if ((request.latitude() == null) != (request.longitude() == null))
            throw ApiException.badRequest("Vĩ độ và kinh độ phải cùng có giá trị hoặc cùng để trống.");
        if ((request.latitude() != null && !Double.isFinite(request.latitude()))
                || (request.longitude() != null && !Double.isFinite(request.longitude())))
            throw ApiException.badRequest("Tọa độ không hợp lệ.");
        MonitoringAddress address = addresses.findByProfileId(profileId).orElseGet(MonitoringAddress::new);
        address.setProfileId(profileId);
        address.setAddressLine(request.addressLine().strip());
        address.setWard(request.ward().strip());
        address.setProvince(request.province().strip());
        address.setCountryCode(request.countryCode().toUpperCase(Locale.ROOT));
        address.setLatitude(request.latitude());
        address.setLongitude(request.longitude());
        return AddressResponse.from(addresses.saveAndFlush(address));
    }

    @Transactional
    public void deleteAddress(UUID ownerId, UUID profileId) {
        requireOwned(ownerId, profileId);
        addresses.findByProfileId(profileId).ifPresent(addresses::delete);
    }

    public List<ContactResponse> listContacts(UUID ownerId, UUID profileId) {
        access.requireAccessible(ownerId, profileId);
        return contacts.findByProfileIdOrderByPriorityAscCreatedAtAsc(profileId).stream().map(ContactResponse::from).toList();
    }

    public ContactResponse getContact(UUID ownerId, UUID profileId, UUID contactId) {
        access.requireAccessible(ownerId, profileId);
        return ContactResponse.from(contacts.findByIdAndProfileId(contactId, profileId).orElseThrow(ApiException::notFound));
    }

    @Transactional
    public ContactResponse createContact(UUID ownerId, UUID profileId, ContactRequest request) {
        requireOwned(ownerId, profileId);
        EmergencyContact contact = new EmergencyContact();
        contact.setProfileId(profileId);
        apply(contact, request);
        return ContactResponse.from(contacts.saveAndFlush(contact));
    }

    @Transactional
    public ContactResponse updateContact(UUID ownerId, UUID profileId, UUID contactId, ContactRequest request) {
        requireOwned(ownerId, profileId);
        EmergencyContact contact = contacts.findByIdAndProfileId(contactId, profileId).orElseThrow(ApiException::notFound);
        apply(contact, request);
        return ContactResponse.from(contacts.saveAndFlush(contact));
    }

    @Transactional
    public void deleteContact(UUID ownerId, UUID profileId, UUID contactId) {
        requireOwned(ownerId, profileId);
        contacts.delete(contacts.findByIdAndProfileId(contactId, profileId).orElseThrow(ApiException::notFound));
    }

    private void apply(CareProfile profile, ProfileRequest request) {
        profile.setFullName(request.fullName().strip());
        profile.setDateOfBirth(request.dateOfBirth());
        profile.setAgeGroup(request.ageGroup());
        profile.setGender(request.gender());
        profile.setMedicalNotes(request.medicalNotes());
    }

    private void apply(EmergencyContact contact, ContactRequest request) {
        String phone = request.phone().strip();
        boolean consent = request.voiceConsent() != null ? request.voiceConsent()
                : contact.isVoiceConsent() && phone.equals(contact.getPhone());
        boolean fallback = request.cameraFallback() != null ? request.cameraFallback() : contact.isCameraFallback();
        if (Boolean.TRUE.equals(request.cameraFallback()) && !consent) {
            throw ApiException.badRequest("Liên hệ dự phòng phải đồng ý nhận cuộc gọi tự động.");
        }
        contact.setFullName(request.fullName().strip());
        contact.setPhone(phone);
        contact.setRelationship(request.relationship().strip());
        contact.setPriority(request.priority());
        contact.setVoiceConsent(consent);
        contact.setCameraFallback(consent && fallback);
    }
}
