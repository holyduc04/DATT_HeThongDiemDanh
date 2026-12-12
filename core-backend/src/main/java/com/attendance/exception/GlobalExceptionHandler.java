package com.attendance.exception;

import com.attendance.enums.ErrorCode;
import com.attendance.module.system.dto.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.NoHandlerFoundException;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiResponse<Object>> handleAppException(AppException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        logger.warn("AppException [{}]: {}", errorCode.getCode(), ex.getMessage());

        ApiResponse<Object> response = ApiResponse.builder()
                .success(false)
                .code(errorCode.getCode())
                .message(ex.getMessage())
                .errors(ex.getDetails())
                .build();

        return ResponseEntity.status(errorCode.getHttpStatus()).body(response);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Object>> handleValidationException(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(error.getField(), error.getDefaultMessage());
        }

        logger.warn("Validation failed: {}", fieldErrors);

        ApiResponse<Object> response = ApiResponse.builder()
                .success(false)
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message(ErrorCode.VALIDATION_FAILED.getMessage())
                .errors(fieldErrors)
                .build();

        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.getHttpStatus()).body(response);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Object>> handleInvalidParameter(MethodArgumentTypeMismatchException ex) {
        String name = ex.getName();
        ApiResponse<Object> response = ApiResponse.builder()
                .success(false)
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("Dữ liệu tham số gửi lên không đúng định dạng.")
                .errors(name != null ? Map.of(name, "Giá trị không đúng định dạng") : null)
                .build();
        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.getHttpStatus()).body(response);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Object>> handleUnsupportedMethod(HttpRequestMethodNotSupportedException ex) {
        ApiResponse<Object> response = ApiResponse.error(ErrorCode.METHOD_NOT_ALLOWED);
        return ResponseEntity.status(ErrorCode.METHOD_NOT_ALLOWED.getHttpStatus()).body(response);
    }

    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Object>> handleUnsupportedMediaType(
            org.springframework.web.HttpMediaTypeNotSupportedException ex) {
        ApiResponse<Object> response = ApiResponse.builder().success(false)
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("Định dạng dữ liệu gửi lên không được hỗ trợ")
                .build();
        return ResponseEntity.status(415).body(response);
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Object>> handleUnreadableRequestBody(
            org.springframework.http.converter.HttpMessageNotReadableException ex) {
        ApiResponse<Object> response = ApiResponse.builder().success(false)
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("Dữ liệu gửi lên không hợp lệ. Vui lòng kiểm tra các trường thông tin.")
                .build();
        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(org.springframework.web.bind.MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Object>> handleMissingParameter(
            org.springframework.web.bind.MissingServletRequestParameterException ex) {
        ApiResponse<Object> response = ApiResponse.builder().success(false)
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("Thiếu tham số bắt buộc")
                .errors(Map.of(ex.getParameterName(), "Vui lòng cung cấp giá trị"))
                .build();
        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.getHttpStatus()).body(response);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Object>> handleAccessDeniedException(AccessDeniedException ex) {
        logger.warn("Access denied: {}", ex.getMessage());
        ApiResponse<Object> response = ApiResponse.error(ErrorCode.UNAUTHORIZED);
        return ResponseEntity.status(ErrorCode.UNAUTHORIZED.getHttpStatus()).body(response);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiResponse<Object>> handleBadCredentialsException(BadCredentialsException ex) {
        logger.warn("Bad credentials: {}", ex.getMessage());
        ApiResponse<Object> response = ApiResponse.error(ErrorCode.INVALID_CREDENTIALS);
        return ResponseEntity.status(ErrorCode.INVALID_CREDENTIALS.getHttpStatus()).body(response);
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ApiResponse<Object>> handleNoHandlerFoundException(NoHandlerFoundException ex) {
        ApiResponse<Object> response = ApiResponse.error(ErrorCode.RESOURCE_NOT_FOUND);
        return ResponseEntity.status(ErrorCode.RESOURCE_NOT_FOUND.getHttpStatus()).body(response);
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Object>> handleDataIntegrity(org.springframework.dao.DataIntegrityViolationException ex) {
        logger.warn("Database constraint rejected request", ex);
        return ResponseEntity.badRequest().body(ApiResponse.error(ErrorCode.VALIDATION_FAILED,
                "Dữ liệu không hợp lệ hoặc đang được sử dụng. Vui lòng kiểm tra lại thông tin."));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Object>> handleMaxUploadSize(
            org.springframework.web.multipart.MaxUploadSizeExceededException ex) {
        logger.warn("Upload exceeded max file size: {}", ex.getMessage());
        ApiResponse<Object> response = ApiResponse.builder()
                .success(false)
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("Tệp tải lên vượt quá dung lượng cho phép (tối đa 4MB).")
                .build();
        return ResponseEntity.status(org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE).body(response);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleGenericException(
            Exception ex,
            HttpServletRequest request,
            HttpServletResponse response) {
        String requestUri = request != null ? request.getRequestURI() : null;
        String contentType = response != null ? response.getContentType() : null;
        boolean isWebSocketOrSockJsPath = requestUri != null && requestUri.startsWith("/ws-attendance");
        boolean isCommitted = response != null && response.isCommitted();
        boolean isNonJsonResponse = contentType != null && !contentType.toLowerCase(Locale.ROOT).contains("json");
        boolean isNonWritableOrAsyncClosed = ex instanceof HttpMessageNotWritableException
                || ex instanceof AsyncRequestNotUsableException;

        if (isWebSocketOrSockJsPath || isCommitted || isNonJsonResponse || isNonWritableOrAsyncClosed) {
            logger.debug("Skipping JSON error response for uri={}, contentType={}, committed={}, ex={}",
                    requestUri, contentType, isCommitted, ex.toString());
            return null;
        }

        logger.error("Unhandled server exception: ", ex);
        ApiResponse<Object> responseBody = ApiResponse.error(ErrorCode.INTERNAL_SERVER_ERROR);
        return ResponseEntity.status(ErrorCode.INTERNAL_SERVER_ERROR.getHttpStatus()).body(responseBody);
    }
}
