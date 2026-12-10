package com.app_theo_doi_suc_khoe.measurement;
import jakarta.validation.constraints.*;import java.math.BigDecimal;import java.time.*;import java.util.*;
public final class MeasurementDtos {
 @io.swagger.v3.oas.annotations.media.Schema(name="HealthMeasurementRequest")
 public record Request(@NotNull HealthMeasurement.Type type,@NotNull @Digits(integer=3,fraction=2) BigDecimal value,
 @Digits(integer=3,fraction=2) BigDecimal secondaryValue,@NotBlank String unit,@NotNull @PastOrPresent Instant measuredAt,@Size(max=2000) String notes){@Override public String toString(){return "MeasurementRequest[redacted]";}}
 @io.swagger.v3.oas.annotations.media.Schema(name="HealthMeasurementResponse")
 public record Response(UUID id,UUID profileId,HealthMeasurement.Type type,BigDecimal value,BigDecimal secondaryValue,String unit,Instant measuredAt,String notes,UUID recordedBy,UUID updatedBy,Instant createdAt,Instant updatedAt){
 static Response from(HealthMeasurement e){return new Response(e.getId(),e.getProfileId(),e.getType(),e.getValue(),e.getSecondaryValue(),e.getUnit(),e.getMeasuredAt(),e.getNotes(),e.getRecordedBy(),e.getUpdatedBy(),e.getCreatedAt(),e.getUpdatedAt());}}
 public enum Bucket {DAY,WEEK,MONTH}
 public record ChartPoint(LocalDate bucketStart,long count,BigDecimal average,BigDecimal secondaryAverage){}
 public record ChartResponse(HealthMeasurement.Type type,String unit,String zoneId,Bucket bucket,List<ChartPoint> points){}
}
