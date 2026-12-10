package com.app_theo_doi_suc_khoe.reminder;
import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;import com.app_theo_doi_suc_khoe.common.HistoryPage;import lombok.RequiredArgsConstructor;import jakarta.validation.Valid;import java.time.*;import java.util.*;import org.springframework.web.bind.annotation.*;import org.springframework.http.*;import org.springframework.security.core.annotation.AuthenticationPrincipal;import io.swagger.v3.oas.annotations.tags.Tag;import static com.app_theo_doi_suc_khoe.reminder.ReminderDtos.*;
@RestController @RequiredArgsConstructor @Tag(name="Nhắc uống thuốc") @RequestMapping("/api/v1/profiles/{profileId}")
public class MedicationController {
 private final MedicationService service;
 @GetMapping("/medication-reminders") List<MedicationResponse> list(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId){return service.list(u.userId(),profileId);}
 @GetMapping("/medication-reminders/{id}") MedicationResponse get(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){return service.get(u.userId(),profileId,id);}
 @PostMapping("/medication-reminders") @ResponseStatus(HttpStatus.CREATED) MedicationResponse create(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@Valid @RequestBody MedicationRequest b){return service.save(u.userId(),profileId,null,b);}
 @PutMapping("/medication-reminders/{id}") MedicationResponse update(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id,@Valid @RequestBody MedicationRequest b){return service.save(u.userId(),profileId,id,b);}
 @DeleteMapping("/medication-reminders/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){service.delete(u.userId(),profileId,id);}
 @GetMapping("/medication-reminders/today") List<TodayDose> today(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId){return service.today(u.userId(),profileId);}
 @GetMapping("/medication-intakes") HistoryPage<IntakeResponse> history(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@RequestParam(required=false) UUID reminderId,@RequestParam(required=false) Instant from,@RequestParam(required=false) Instant to,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.history(u.userId(),profileId,reminderId,from,to,page,size);}
 @GetMapping("/medication-intakes/{id}")
 IntakeResponse intake(@AuthenticationPrincipal AccountPrincipal user, @PathVariable UUID profileId, @PathVariable UUID id) {
    return service.intake(user.userId(), profileId, id);
 }
 @PutMapping("/medication-intakes/{id}/confirmation") IntakeResponse confirm(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id,@Valid @RequestBody IntakeRequest b){return service.confirm(u.userId(),profileId,id,b);}
}
