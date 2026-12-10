package com.app_theo_doi_suc_khoe.medical.document;
import com.app_theo_doi_suc_khoe.auth.AccountPrincipal; import com.app_theo_doi_suc_khoe.common.HistoryPage;
import lombok.RequiredArgsConstructor; import org.springframework.http.*; import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*; import org.springframework.web.multipart.MultipartFile; import java.util.UUID; import java.nio.charset.StandardCharsets;
import io.swagger.v3.oas.annotations.tags.Tag; import static com.app_theo_doi_suc_khoe.medical.document.MedicalDocumentService.*;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/profiles/{profileId}/medical/documents") @Tag(name="Tài liệu bệnh án")
public class MedicalDocumentController {
 private final MedicalDocumentService service;
 @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED)
 DocumentResponse upload(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@RequestParam(required=false) UUID historyId,@RequestPart MultipartFile file){return service.upload(u.userId(),profileId,historyId,file);}
 @GetMapping HistoryPage<DocumentResponse> list(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.list(u.userId(),profileId,page,size);}
 @GetMapping("/{id}") DocumentResponse get(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){return service.get(u.userId(),profileId,id);}
 @GetMapping("/{id}/download") ResponseEntity<byte[]> download(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){var d=service.download(u.userId(),profileId,id);return ResponseEntity.ok().contentType(MediaType.parseMediaType(d.contentType())).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(d.name(),StandardCharsets.UTF_8).build().toString()).cacheControl(CacheControl.noStore()).body(d.data());}
 @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@AuthenticationPrincipal AccountPrincipal u,@PathVariable UUID profileId,@PathVariable UUID id){service.delete(u.userId(),profileId,id);}
}
