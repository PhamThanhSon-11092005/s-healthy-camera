package com.app_theo_doi_suc_khoe.medical;
import com.app_theo_doi_suc_khoe.common.*; import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService; import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional; import java.util.*;
import com.app_theo_doi_suc_khoe.medical.document.MedicalDocumentRepository;
import static com.app_theo_doi_suc_khoe.medical.MedicalDtos.*;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class MedicalService { private final ProfileAccessService access;
 private final MedicalDocumentRepository documents;
private final ChronicConditionRepository chronicConditions;
public List<ChronicConditionResponse> listChronicCondition(UUID u,UUID p){access.requireAccessible(u,p);return chronicConditions.findByProfileIdOrderByCreatedAtDesc(p).stream().map(ChronicConditionResponse::from).toList();}
 public ChronicConditionResponse getChronicCondition(UUID u,UUID p,UUID id){access.requireAccessible(u,p);return ChronicConditionResponse.from(chronicConditions.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound));}
 @Transactional public ChronicConditionResponse saveChronicCondition(UUID u,UUID p,UUID id,ChronicConditionRequest b){access.lockOwned(u,p);ChronicCondition e=id==null?new ChronicCondition():chronicConditions.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound);if(id==null){e.setProfileId(p);e.setRecordedBy(u);}e.setUpdatedBy(u);e.setName(b.name().strip());e.setDiagnosedOn(b.diagnosedOn());e.setMonitoring(b.monitoring());e.setNotes(b.notes());return ChronicConditionResponse.from(chronicConditions.saveAndFlush(e));}
 @Transactional public void deleteChronicCondition(UUID u,UUID p,UUID id){access.lockOwned(u,p);chronicConditions.delete(chronicConditions.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound));}
private final MedicalHistoryRepository medicalHistories;
public List<MedicalHistoryResponse> listMedicalHistory(UUID u,UUID p){access.requireAccessible(u,p);return medicalHistories.findByProfileIdOrderByCreatedAtDesc(p).stream().map(MedicalHistoryResponse::from).toList();}
 public MedicalHistoryResponse getMedicalHistory(UUID u,UUID p,UUID id){access.requireAccessible(u,p);return MedicalHistoryResponse.from(medicalHistories.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound));}
 @Transactional public MedicalHistoryResponse saveMedicalHistory(UUID u,UUID p,UUID id,MedicalHistoryRequest b){access.lockOwned(u,p);MedicalHistory e=id==null?new MedicalHistory():medicalHistories.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound);if(id==null){e.setProfileId(p);e.setRecordedBy(u);}e.setUpdatedBy(u);e.setName(b.name().strip());e.setOccurredOn(b.occurredOn());e.setTreatment(b.treatment());e.setNotes(b.notes());return MedicalHistoryResponse.from(medicalHistories.saveAndFlush(e));}
 @Transactional public void deleteMedicalHistory(UUID u,UUID p,UUID id){access.lockOwned(u,p);documents.unlinkHistory(id);medicalHistories.delete(medicalHistories.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound));}
private final MedicalAllergyRepository medicalAllergys;
public List<MedicalAllergyResponse> listMedicalAllergy(UUID u,UUID p){access.requireAccessible(u,p);return medicalAllergys.findByProfileIdOrderByCreatedAtDesc(p).stream().map(MedicalAllergyResponse::from).toList();}
 public MedicalAllergyResponse getMedicalAllergy(UUID u,UUID p,UUID id){access.requireAccessible(u,p);return MedicalAllergyResponse.from(medicalAllergys.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound));}
 @Transactional public MedicalAllergyResponse saveMedicalAllergy(UUID u,UUID p,UUID id,MedicalAllergyRequest b){access.lockOwned(u,p);MedicalAllergy e=id==null?new MedicalAllergy():medicalAllergys.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound);if(id==null){e.setProfileId(p);e.setRecordedBy(u);}e.setUpdatedBy(u);e.setAllergen(b.allergen().strip());e.setAllergyType(b.allergyType().strip());e.setManifestations(b.manifestations());e.setReportedSeverity(b.reportedSeverity().strip());e.setNotes(b.notes());return MedicalAllergyResponse.from(medicalAllergys.saveAndFlush(e));}
 @Transactional public void deleteMedicalAllergy(UUID u,UUID p,UUID id){access.lockOwned(u,p);medicalAllergys.delete(medicalAllergys.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound));}
}
