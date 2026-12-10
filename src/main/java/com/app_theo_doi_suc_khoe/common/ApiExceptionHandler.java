package com.app_theo_doi_suc_khoe.common;

import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    ResponseEntity<ProblemDetail> handleUploadSize(Exception error) {
        return problem(HttpStatus.PAYLOAD_TOO_LARGE, "Tài liệu vượt quá dung lượng cho phép.", null);
    }
    @ExceptionHandler(org.springframework.web.multipart.support.MissingServletRequestPartException.class)
    ResponseEntity<ProblemDetail> handleMissingPart(Exception error) {
        return problem(HttpStatus.BAD_REQUEST, "Thiếu tệp tải lên.", null);
    }
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handleApi(ApiException error) {
        return problem(error.getStatus(), error.getMessage(), null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> handleValidation(MethodArgumentNotValidException error) {
        Map<String, String> fields = new LinkedHashMap<>();
        error.getBindingResult().getFieldErrors().forEach(e -> fields.putIfAbsent(e.getField(), e.getDefaultMessage()));
        return problem(HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ.", fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            ConstraintViolationException.class})
    ResponseEntity<ProblemDetail> handleMalformed(Exception error) {
        return problem(HttpStatus.BAD_REQUEST, "Kiểm tra JSON, kiểu dữ liệu, ngày tháng và mã tài nguyên.", null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ProblemDetail> handleConflict(DataIntegrityViolationException error) {
        return problem(HttpStatus.CONFLICT, "Dữ liệu trùng lặp hoặc tài nguyên đã thay đổi. Vui lòng tải lại.", null);
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail, Map<String, String> errors) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        if (errors != null) body.setProperty("errors", errors);
        return ResponseEntity.status(status).body(body);
    }
}
