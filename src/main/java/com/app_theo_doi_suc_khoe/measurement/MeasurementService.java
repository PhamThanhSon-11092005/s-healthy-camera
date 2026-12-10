package com.app_theo_doi_suc_khoe.measurement;
import com.app_theo_doi_suc_khoe.common.*;import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService;import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;import org.springframework.http.HttpStatus;
import org.springframework.data.jpa.domain.Specification;import java.util.*;import java.time.*;import java.time.temporal.*;import java.math.*;
import static com.app_theo_doi_suc_khoe.measurement.MeasurementDtos.*;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class MeasurementService {
 private final HealthMeasurementRepository measurements;private final ProfileAccessService access;
 public HistoryPage<Response> list(UUID u,UUID p,HealthMeasurement.Type type,Instant from,Instant to,int page,int size){
  access.requireAccessible(u,p);if(from!=null&&to!=null&&from.isAfter(to))throw ApiException.badRequest("from phải trước hoặc bằng to.");
  Specification<HealthMeasurement> f=(r,q,b)->b.equal(r.get("profileId"),p);
  if(type!=null)f=f.and((r,q,b)->b.equal(r.get("type"),type));
  if(from!=null)f=f.and((r,q,b)->b.greaterThanOrEqualTo(r.get("measuredAt"),from));if(to!=null)f=f.and((r,q,b)->b.lessThanOrEqualTo(r.get("measuredAt"),to));
  return HistoryPage.from(measurements.findAll(f,HistoryPage.request(page,size,"measuredAt","id")),Response::from);
 }
 public Response get(UUID u,UUID p,UUID id){access.requireAccessible(u,p);return Response.from(require(p,id));}
 @Transactional public Response save(UUID u,UUID p,UUID id,Request b){
  var profile=access.lockAccessible(u,p);var e=id==null?new HealthMeasurement():require(p,id);
  if(id!=null&&!profile.getOwnerId().equals(u)&&!e.getRecordedBy().equals(u))throw new ApiException(HttpStatus.FORBIDDEN,"Chỉ chủ hồ sơ hoặc người nhập được sửa bản ghi.");
  validate(b);if(id==null){e.setProfileId(p);e.setRecordedBy(u);}e.setUpdatedBy(u);e.setType(b.type());e.setValue(b.value());e.setSecondaryValue(b.secondaryValue());e.setUnit(b.unit());e.setMeasuredAt(b.measuredAt().truncatedTo(ChronoUnit.MICROS));e.setNotes(b.notes());return Response.from(measurements.saveAndFlush(e));
 }
 @Transactional public void delete(UUID u,UUID p,UUID id){var profile=access.lockAccessible(u,p);var e=require(p,id);if(!profile.getOwnerId().equals(u)&&!e.getRecordedBy().equals(u))throw new ApiException(HttpStatus.FORBIDDEN,"Chỉ chủ hồ sơ hoặc người nhập được xóa.");measurements.delete(e);}
 public ChartResponse chart(UUID u,UUID p,HealthMeasurement.Type type,LocalDate from,LocalDate to,String zone,Bucket bucket){
  access.requireAccessible(u,p);ZoneId z;try{z=ZoneId.of(zone);}catch(DateTimeException e){throw ApiException.badRequest("Múi giờ không hợp lệ.");}
  if(from==null||to==null||from.isAfter(to)||ChronoUnit.DAYS.between(from,to)>366)throw ApiException.badRequest("Khoảng biểu đồ tối đa 367 ngày, from không sau to.");
  var rows=measurements.findByProfileIdAndTypeAndMeasuredAtGreaterThanEqualAndMeasuredAtLessThanOrderByMeasuredAtAsc(p,type,from.atStartOfDay(z).toInstant(),to.plusDays(1).atStartOfDay(z).toInstant());
  Map<LocalDate,List<HealthMeasurement>> groups=new TreeMap<>();
  for(var e:rows){LocalDate day=e.getMeasuredAt().atZone(z).toLocalDate();LocalDate key=switch(bucket){case DAY->day;case WEEK->day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));case MONTH->day.withDayOfMonth(1);};groups.computeIfAbsent(key,k->new ArrayList<>()).add(e);}
  var points=groups.entrySet().stream().map(e->new ChartPoint(e.getKey(),e.getValue().size(),avg(e.getValue(),false),type==HealthMeasurement.Type.BLOOD_PRESSURE?avg(e.getValue(),true):null)).toList();
  return new ChartResponse(type,unit(type),zone,bucket,points);
 }
 private BigDecimal avg(List<HealthMeasurement> rows,boolean second){return rows.stream().map(e->second?e.getSecondaryValue():e.getValue()).reduce(BigDecimal.ZERO,BigDecimal::add).divide(BigDecimal.valueOf(rows.size()),2,RoundingMode.HALF_UP);}
 private HealthMeasurement require(UUID p,UUID id){return measurements.findByIdAndProfileId(id,p).orElseThrow(ApiException::notFound);}
 private String unit(HealthMeasurement.Type t){return switch(t){case BLOOD_PRESSURE->"mmHg";case HEART_RATE->"bpm";case TEMPERATURE->"C";};}
 private void validate(Request b){
  // Broad input/sensor bounds, NOT diagnostic or normal-health thresholds.
  BigDecimal min=b.type()==HealthMeasurement.Type.TEMPERATURE?new BigDecimal("20"):BigDecimal.ONE;
  BigDecimal max=new BigDecimal(b.type()==HealthMeasurement.Type.TEMPERATURE?"50":b.type()==HealthMeasurement.Type.HEART_RATE?"400":"500");
  if(!unit(b.type()).equals(b.unit())||b.value().compareTo(min)<0||b.value().compareTo(max)>0)throw ApiException.badRequest("Sai đơn vị hoặc ngoài biên nhập liệu kỹ thuật.");
  if(b.type()==HealthMeasurement.Type.BLOOD_PRESSURE){if(b.secondaryValue()==null||b.secondaryValue().signum()<=0||b.secondaryValue().compareTo(b.value())>0)throw ApiException.badRequest("Huyết áp cần hai giá trị hợp lệ.");}
  else if(b.secondaryValue()!=null)throw ApiException.badRequest("Chỉ huyết áp nhận giá trị thứ hai.");
 }
}
