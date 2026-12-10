package com.app_theo_doi_suc_khoe.shift;

import com.app_theo_doi_suc_khoe.common.*;
import com.app_theo_doi_suc_khoe.notification.CareNotificationService;
import com.app_theo_doi_suc_khoe.profile.CareProfile;
import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import static com.app_theo_doi_suc_khoe.notification.CareNotification.Kind.*;
import static com.app_theo_doi_suc_khoe.shift.CareShiftDtos.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CareShiftService {
    private final CareShiftRepository shifts;
    private final CareHandoverRepository handovers;
    private final ProfileAccessService access;
    private final CareNotificationService notifications;
    private final Clock clock;

    public HistoryPage<ShiftResponse> list(UUID userId, UUID profileId, UUID assigneeId, Instant from, Instant to,
                                          int page, int size) {
        access.requireAccessible(userId, profileId);
        if (from != null && to != null && !from.isBefore(to))
            throw ApiException.badRequest("from phải trước to.");
        Specification<CareShift> filter = (root, query, cb) -> cb.equal(root.get("profileId"), profileId);
        if (assigneeId != null) filter = filter.and((root, query, cb) -> cb.equal(root.get("assigneeId"), assigneeId));
        if (from != null) filter = filter.and((root, query, cb) -> cb.greaterThan(root.get("endsAt"), from));
        if (to != null) filter = filter.and((root, query, cb) -> cb.lessThan(root.get("startsAt"), to));
        return HistoryPage.from(shifts.findAll(filter, HistoryPage.request(page, size, "startsAt", "id")), ShiftResponse::from);
    }

    public ShiftResponse get(UUID userId, UUID profileId, UUID shiftId) {
        access.requireAccessible(userId, profileId);
        return ShiftResponse.from(requireShift(profileId, shiftId), handovers.existsBySourceShiftIdOrTargetShiftId(shiftId, shiftId));
    }

    @Transactional
    public ShiftResponse create(UUID userId, UUID profileId, ShiftRequest body) {
        CareProfile profile = access.lockOwned(userId, profileId);
        CareShift shift = new CareShift();
        validateSchedule(profile, body, shift.getId());
        shift.setProfileId(profileId);
        apply(shift, body);
        shifts.saveAndFlush(shift);
        notifications.send(profileId, List.of(shift.getAssigneeId()), SHIFT_ASSIGNED, shift.getId());
        return ShiftResponse.from(shift);
    }

    @Transactional
    public ShiftResponse update(UUID userId, UUID profileId, UUID shiftId, ShiftRequest body) {
        CareProfile profile = access.lockOwned(userId, profileId);
        CareShift shift = requireShift(profileId, shiftId);
        requireEditable(shiftId);
        validateSchedule(profile, body, shiftId);
        apply(shift, body);
        shifts.saveAndFlush(shift);
        notifications.send(profileId, List.of(shift.getAssigneeId()), SHIFT_ASSIGNED, shiftId);
        return ShiftResponse.from(shift);
    }

    @Transactional
    public void delete(UUID userId, UUID profileId, UUID shiftId) {
        access.lockOwned(userId, profileId);
        CareShift shift = requireShift(profileId, shiftId);
        requireEditable(shiftId);
        shifts.delete(shift);
    }

    public HandoverResponse getHandover(UUID userId, UUID profileId, UUID shiftId) {
        access.requireAccessible(userId, profileId);
        return HandoverResponse.from(requireHandover(profileId, shiftId));
    }

    @Transactional
    public HandoverResponse submit(UUID userId, UUID profileId, UUID shiftId, HandoverRequest body) {
        access.lockAccessible(userId, profileId);
        CareShift source = requireShift(profileId, shiftId);
        CareShift target = requireShift(profileId, body.targetShiftId());
        if (!source.getAssigneeId().equals(userId))
            throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ người được phân công ca này mới được gửi bàn giao.");
        if (source.getId().equals(target.getId()) || target.getStartsAt().isBefore(source.getEndsAt()))
            throw ApiException.badRequest("Ca nhận bàn giao phải bắt đầu từ thời điểm ca hiện tại kết thúc trở đi.");
        if (handovers.findBySourceShiftIdAndProfileId(shiftId, profileId).isPresent())
            throw new ApiException(HttpStatus.CONFLICT, "Ca này đã gửi bàn giao.");
        CareHandover handover = new CareHandover();
        handover.setProfileId(profileId);
        handover.setSourceShiftId(shiftId);
        handover.setTargetShiftId(target.getId());
        handover.setSubmittedBy(userId);
        handover.setCompletedNotes(body.completedNotes().strip());
        handover.setPendingNotes(body.pendingNotes() == null ? null : body.pendingNotes().strip());
        handovers.saveAndFlush(handover);
        notifications.send(profileId, List.of(target.getAssigneeId()), HANDOVER_SUBMITTED, shiftId);
        return HandoverResponse.from(handover);
    }

    @Transactional
    public HandoverResponse accept(UUID userId, UUID profileId, UUID shiftId) {
        access.lockAccessible(userId, profileId);
        CareHandover handover = requireHandover(profileId, shiftId);
        CareShift target = requireShift(profileId, handover.getTargetShiftId());
        if (!target.getAssigneeId().equals(userId))
            throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ người phụ trách ca sau mới được xác nhận nhận bàn giao.");
        if (handover.getAcceptedAt() == null) {
            handover.setAcceptedBy(userId);
            handover.setAcceptedAt(clock.instant());
            handovers.saveAndFlush(handover);
            notifications.send(profileId, List.of(handover.getSubmittedBy()), HANDOVER_ACCEPTED, shiftId);
        }
        return HandoverResponse.from(handover);
    }

    private CareShift requireShift(UUID profileId, UUID shiftId) {
        return shifts.findByIdAndProfileId(shiftId, profileId).orElseThrow(ApiException::notFound);
    }

    private CareHandover requireHandover(UUID profileId, UUID shiftId) {
        return handovers.findBySourceShiftIdAndProfileId(shiftId, profileId).orElseThrow(ApiException::notFound);
    }

    private void requireEditable(UUID shiftId) {
        if (handovers.existsBySourceShiftIdOrTargetShiftId(shiftId, shiftId))
            throw new ApiException(HttpStatus.CONFLICT, "Ca đã liên quan đến bàn giao, không thể sửa hoặc xóa.");
    }

    private void validateSchedule(CareProfile profile, ShiftRequest body, UUID excludedId) {
        Instant startsAt = body.startsAt().truncatedTo(ChronoUnit.MICROS);
        Instant endsAt = body.endsAt().truncatedTo(ChronoUnit.MICROS);
        if (!startsAt.isBefore(endsAt)) throw ApiException.badRequest("Giờ kết thúc phải sau giờ bắt đầu.");
        if (!access.isCaregiver(profile, body.assigneeId()))
            throw ApiException.badRequest("Người được phân công phải là chủ hồ sơ hoặc người chăm sóc được chia sẻ.");
        if (shifts.countOverlapping(profile.getId(), startsAt, endsAt, excludedId) > 0)
            throw new ApiException(HttpStatus.CONFLICT, "Khung giờ đã có ca phụ trách hồ sơ này.");
    }

    private void apply(CareShift shift, ShiftRequest body) {
        shift.setAssigneeId(body.assigneeId());
        shift.setStartsAt(body.startsAt().truncatedTo(ChronoUnit.MICROS));
        shift.setEndsAt(body.endsAt().truncatedTo(ChronoUnit.MICROS));
        shift.setNotes(body.notes() == null ? null : body.notes().strip());
    }
}
