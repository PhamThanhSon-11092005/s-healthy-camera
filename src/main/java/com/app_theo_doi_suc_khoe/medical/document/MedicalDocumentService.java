package com.app_theo_doi_suc_khoe.medical.document;
import com.app_theo_doi_suc_khoe.common.*;
import com.app_theo_doi_suc_khoe.medical.MedicalHistoryRepository;
import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService;
import lombok.RequiredArgsConstructor; import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional; import org.springframework.transaction.support.*;
import org.springframework.web.multipart.MultipartFile; import org.springframework.http.HttpStatus;
import java.io.*; import java.nio.charset.StandardCharsets; import java.security.*; import java.time.*; import java.util.*;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class MedicalDocumentService {
 private final ProfileAccessService access; private final MedicalDocumentRepository documents;
 private final MedicalHistoryRepository histories; private final FileDeletionRepository deletions;
 private final MedicalFileStorage files;
 public record DocumentResponse(UUID id,UUID profileId,UUID historyId,String originalName,String contentType,long sizeBytes,UUID recordedBy,Instant createdAt){
  static DocumentResponse from(MedicalDocument d){return new DocumentResponse(d.getId(),d.getProfileId(),d.getHistoryId(),d.getOriginalName(),d.getContentType(),d.getSizeBytes(),d.getRecordedBy(),d.getCreatedAt());}}
 public record Download(String name,String contentType,byte[] data){@Override public String toString(){return "Download[redacted]";}}
 public HistoryPage<DocumentResponse> list(UUID user,UUID profile,int page,int size){access.requireAccessible(user,profile);return HistoryPage.from(documents.findByProfileId(profile,HistoryPage.request(page,size,"createdAt","id")),DocumentResponse::from);}
 public DocumentResponse get(UUID user,UUID profile,UUID id){access.requireAccessible(user,profile);return DocumentResponse.from(require(profile,id));}
 public Download download(UUID user,UUID profile,UUID id){access.requireAccessible(user,profile);var d=require(profile,id);return new Download(d.getOriginalName(),d.getContentType(),files.read(d.getStorageKey()));}
 @Transactional public DocumentResponse upload(UUID user,UUID profile,UUID history,MultipartFile file){
  access.lockOwned(user,profile);
  if(history!=null)histories.findByIdAndProfileId(history,profile).orElseThrow(ApiException::notFound);
  if(file.isEmpty()||file.getSize()>10*1024*1024)throw ApiException.badRequest("Tài liệu phải từ 1 byte đến 10 MB.");
  byte[] data;try{data=file.getInputStream().readNBytes(10*1024*1024+1);}catch(IOException e){throw ApiException.badRequest("Không đọc được tài liệu.");}
  if(data.length>10*1024*1024)throw ApiException.badRequest("Tài liệu tối đa 10 MB.");
  String name=Optional.ofNullable(file.getOriginalFilename()).orElse("document").replace('\\','/');name=name.substring(name.lastIndexOf('/')+1).replaceAll("[\\p{Cntrl}]","");
  if(name.isBlank()||name.length()>255)throw ApiException.badRequest("Tên tài liệu không hợp lệ.");
  String lower=name.toLowerCase(Locale.ROOT);String type;
  if(lower.endsWith(".pdf")&&data.length>=5&&new String(data,0,5,StandardCharsets.US_ASCII).equals("%PDF-"))type="application/pdf";
  else if(lower.endsWith(".png")&&data.length>=8&&Arrays.equals(Arrays.copyOf(data,8),new byte[]{(byte)137,80,78,71,13,10,26,10}))type="image/png";
  else if((lower.endsWith(".jpg")||lower.endsWith(".jpeg"))&&data.length>=3&&data[0]==(byte)255&&data[1]==(byte)216&&data[2]==(byte)255)type="image/jpeg";
  else throw ApiException.badRequest("Chỉ nhận PDF, PNG, JPG/JPEG có chữ ký tệp phù hợp.");
  String digest;try{digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
  if(documents.existsByProfileIdAndSha256(profile,digest))throw new ApiException(HttpStatus.CONFLICT,"Tài liệu đã tồn tại trong hồ sơ.");
  MedicalDocument d=new MedicalDocument();d.setProfileId(profile);d.setHistoryId(history);d.setRecordedBy(user);d.setOriginalName(name);d.setContentType(type);d.setSizeBytes(data.length);d.setSha256(digest);d.setStorageKey(d.getId().toString());
  // Register compensation before I/O: a failed DB flush/commit removes the stored object.
  TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){@Override public void afterCompletion(int status){if(status!=STATUS_COMMITTED)files.remove(d.getStorageKey());}});
  files.put(d.getStorageKey(),data);return DocumentResponse.from(documents.saveAndFlush(d));
 }
 @Transactional public void delete(UUID user,UUID profile,UUID id){access.lockOwned(user,profile);var d=require(profile,id);queue(d);documents.delete(d);}
 @Transactional public void queueProfileDeletion(UUID profile){documents.findByProfileId(profile).forEach(this::queue);}
 private void queue(MedicalDocument d){FileDeletionTask task=new FileDeletionTask();task.setStorageKey(d.getStorageKey());deletions.save(task);}
 private MedicalDocument require(UUID profile,UUID id){return documents.findByIdAndProfileId(id,profile).orElseThrow(ApiException::notFound);}
}
