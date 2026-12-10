package com.app_theo_doi_suc_khoe.measurement;
import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;import com.app_theo_doi_suc_khoe.common.HistoryPage;import lombok.RequiredArgsConstructor;import jakarta.validation.Valid;
import org.springframework.http.*;import org.springframework.security.core.annotation.AuthenticationPrincipal;import org.springframework.web.bind.annotation.*;
import java.util.*;import java.time.*;import io.swagger.v3.oas.annotations.tags.Tag;import static com.app_theo_doi_suc_khoe.measurement.MeasurementDtos.*;
@RestController @RequiredArgsConstructor @Tag(name="Chỉ số sức khỏe") @RequestMapping("/api/v1/profiles/{profileId}/health-measurements")
public class MeasurementController {
 private final MeasurementService service;
 @GetMapping HistoryPage<Response> list(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@RequestParam(required=false) HealthMeasurement.Type type,@RequestParam(required=false) Instant from,@RequestParam(required=false) Instant to,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.list(u.userId(),profileId,type,from,to,page,size);}
 @GetMapping("/{id}") Response get(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){return service.get(u.userId(),profileId,id);}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) Response create(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@Valid @RequestBody Request b){return service.save(u.userId(),profileId,null,b);}
 @PutMapping("/{id}") Response update(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id,@Valid @RequestBody Request b){return service.save(u.userId(),profileId,id,b);}
 @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){service.delete(u.userId(),profileId,id);}
 @GetMapping("/chart") ChartResponse chart(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@RequestParam HealthMeasurement.Type type,@RequestParam LocalDate from,@RequestParam LocalDate to,@RequestParam(defaultValue="Asia/Ho_Chi_Minh") String zoneId,@RequestParam(defaultValue="DAY") Bucket bucket){return service.chart(u.userId(),profileId,type,from,to,zoneId,bucket);}
}
