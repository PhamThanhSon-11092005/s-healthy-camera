package com.app_theo_doi_suc_khoe.medical.document;
import com.app_theo_doi_suc_khoe.common.ApiException;
import org.springframework.beans.factory.annotation.Value; import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus; import java.nio.file.*; import java.io.*; import java.time.*; import java.util.*;
@Component
public class MedicalFileStorage {
 private final Path root;
 public MedicalFileStorage(@Value("${app.medical.storage-directory:.shealthy-storage}") String directory){root=Path.of(directory).toAbsolutePath().normalize();}
 private Path path(String key){UUID.fromString(key);return root.resolve(key);}
 public void put(String key,byte[] data){
  Path temporary=null;
  try {
   Files.createDirectories(root);
   if(Files.isSymbolicLink(root)) throw new IOException();
   temporary=Files.createTempFile(root,".upload-",".part");
   Files.write(temporary,data);
   try {Files.move(temporary,path(key),StandardCopyOption.ATOMIC_MOVE);}
   catch(AtomicMoveNotSupportedException e){Files.move(temporary,path(key));}
  } catch(IOException e){throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"Không thể lưu tài liệu. Vui lòng thử lại.");}
  finally{if(temporary!=null)try{Files.deleteIfExists(temporary);}catch(IOException ignored){}}
 }
 public byte[] read(String key){try{if(Files.isSymbolicLink(path(key)))throw new IOException();return Files.readAllBytes(path(key));}
  catch(IOException e){throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"Tài liệu tạm thời không đọc được.");}}
 public boolean remove(String key){try{Files.deleteIfExists(path(key));return true;}catch(IOException e){return false;}}
 public List<String> stale(Instant before){
  if(!Files.isDirectory(root)||Files.isSymbolicLink(root))return List.of();
  try(var files=Files.list(root)){return files.filter(p->!Files.isSymbolicLink(p)).filter(p->{try{return Files.getLastModifiedTime(p).toInstant().isBefore(before);}catch(IOException e){return false;}})
   .map(p->p.getFileName().toString()).filter(n->n.matches("[a-f0-9-]{36}")).limit(100).toList();}
  catch(IOException e){return List.of();}
 }
}
