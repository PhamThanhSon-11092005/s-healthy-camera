package com.app_theo_doi_suc_khoe.incident;
import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;import com.app_theo_doi_suc_khoe.common.HistoryPage;import jakarta.validation.Valid;import lombok.RequiredArgsConstructor;import java.util.*;import java.time.*;
import org.springframework.http.*;import org.springframework.security.core.annotation.AuthenticationPrincipal;import org.springframework.web.bind.annotation.*;import io.swagger.v3.oas.annotations.tags.Tag;import static com.app_theo_doi_suc_khoe.incident.IncidentDtos.*;
@RestController @RequiredArgsConstructor @Tag(name="Sự cố gia đình") @RequestMapping("/api/v1/profiles/{profileId}/incidents")
public class IncidentController {
 private final IncidentService service;
 @PostMapping @ResponseStatus(HttpStatus.CREATED) Response create(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@Valid @RequestBody Request b){return service.create(u.userId(),profileId,b);}
 @GetMapping HistoryPage<Response> list(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@RequestParam(required=false) CareIncident.Status status,@RequestParam(required=false) CareIncident.Type type,@RequestParam(required=false) Instant from,@RequestParam(required=false) Instant to,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.list(u.userId(),profileId,status,type,from,to,page,size);}
 @GetMapping("/{id}") Response get(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){return service.get(u.userId(),profileId,id);}
 @PutMapping("/{id}") Response update(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id,@Valid @RequestBody Request b){return service.update(u.userId(),profileId,id,b);}
 @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){service.delete(u.userId(),profileId,id);}
 @PostMapping("/{id}/acknowledge") Response ack(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){return service.acknowledge(u.userId(),profileId,id);}
 @PutMapping("/{id}/status") Response status(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id,@Valid @RequestBody StatusRequest b){return service.transition(u.userId(),profileId,id,b);}
 @GetMapping("/{id}/history") HistoryPage<EventResponse> history(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.history(u.userId(),profileId,id,page,size);}
 @GetMapping("/{id}/evidence") List<EvidenceResponse> evidence(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){return service.evidence(u.userId(),profileId,id);}
 @PostMapping("/{id}/evidence") @ResponseStatus(HttpStatus.CREATED) void attach(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id,@Valid @RequestBody EvidenceRequest b){service.attach(u.userId(),profileId,id,b.documentId());}
 @DeleteMapping("/{id}/evidence/{documentId}") @ResponseStatus(HttpStatus.NO_CONTENT) void unlink(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id,@PathVariable UUID documentId){service.unlink(u.userId(),profileId,id,documentId);}
}
