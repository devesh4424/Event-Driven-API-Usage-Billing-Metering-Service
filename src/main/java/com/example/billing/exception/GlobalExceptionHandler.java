package com.example.billing.exception;

import com.example.billing.dto.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(CustomerNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleCustomerNotFound(
            CustomerNotFoundException ex, HttpServletRequest request) {
        log.warn("Customer not found: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("CUSTOMER_NOT_FOUND", request)));
    }

    @ExceptionHandler(PlanNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handlePlanNotFound(
            PlanNotFoundException ex, HttpServletRequest request) {
        log.warn("Plan not found: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("PLAN_NOT_FOUND", request)));
    }

    @ExceptionHandler(ApiKeyNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleApiKeyNotFound(
            ApiKeyNotFoundException ex, HttpServletRequest request) {
        log.warn("API key not found: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("API_KEY_NOT_FOUND", request)));
    }

    @ExceptionHandler(InvoiceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvoiceNotFound(
            InvoiceNotFoundException ex, HttpServletRequest request) {
        log.warn("Invoice not found: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("INVOICE_NOT_FOUND", request)));
    }

    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ApiResponse<Void>> handleDuplicateEmail(
            DuplicateEmailException ex, HttpServletRequest request) {
        log.warn("Duplicate email: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("DUPLICATE_EMAIL", request)));
    }

    @ExceptionHandler(DuplicatePlanException.class)
    public ResponseEntity<ApiResponse<Void>> handleDuplicatePlan(
            DuplicatePlanException ex, HttpServletRequest request) {
        log.warn("Duplicate plan: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("DUPLICATE_PLAN", request)));
    }

    @ExceptionHandler(DuplicateEventException.class)
    public ResponseEntity<ApiResponse<Void>> handleDuplicateEvent(
            DuplicateEventException ex, HttpServletRequest request) {
        log.debug("Duplicate event: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("DUPLICATE_EVENT", request)));
    }

    @ExceptionHandler(QuotaExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleQuotaExceeded(
            QuotaExceededException ex, HttpServletRequest request) {
        log.warn("Quota exceeded: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("QUOTA_EXCEEDED", request)));
    }

    @ExceptionHandler(ApiKeyLimitExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleApiKeyLimitExceeded(
            ApiKeyLimitExceededException ex, HttpServletRequest request) {
        log.warn("API key limit exceeded: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("API_KEY_LIMIT_EXCEEDED", request)));
    }

    @ExceptionHandler(BillingException.class)
    public ResponseEntity<ApiResponse<Void>> handleBillingException(
            BillingException ex, HttpServletRequest request) {
        log.error("Billing error: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(ex.getMessage(), createErrorDetails("BILLING_ERROR", request)));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidationErrors(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });
        log.warn("Validation failed: {}", errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.<Map<String, String>>builder()
                        .success(false)
                        .message("Validation failed")
                        .data(errors)
                        .error(createErrorDetails("VALIDATION_ERROR", request))
                        .build());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGenericException(
            Exception ex, HttpServletRequest request) {
        log.error("Unexpected error", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("An unexpected error occurred", 
                        createErrorDetails("INTERNAL_ERROR", request)));
    }

    private ApiResponse.ErrorDetails createErrorDetails(String code, HttpServletRequest request) {
        return ApiResponse.ErrorDetails.builder()
                .code(code)
                .path(request.getRequestURI())
                .build();
    }
}
