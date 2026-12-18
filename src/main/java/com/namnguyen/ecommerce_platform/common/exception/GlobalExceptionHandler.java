package com.namnguyen.ecommerce_platform.common.exception;

import com.namnguyen.ecommerce_platform.cart.exception.InvalidCartStateException;
import com.namnguyen.ecommerce_platform.cart.exception.InvalidQuantityException;
import com.namnguyen.ecommerce_platform.common.idempotency.exception.IdempotencyKeyMismatchException;
import com.namnguyen.ecommerce_platform.common.idempotency.exception.IdempotencyConflictException;
import com.namnguyen.ecommerce_platform.common.response.ValidationErrorResponse;
import com.namnguyen.ecommerce_platform.order.exception.InvalidOrderException;
import com.namnguyen.ecommerce_platform.order.exception.InvalidOrderStateException;
import com.namnguyen.ecommerce_platform.payment.exception.InvalidPaymentStateException;
import com.namnguyen.ecommerce_platform.product.exception.InsufficientStockException;
import com.namnguyen.ecommerce_platform.product.exception.ProductVersionConflictException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.core.MethodParameter;
import com.namnguyen.ecommerce_platform.common.response.ApiErrorResponse;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import tools.jackson.databind.exc.InvalidFormatException;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.namnguyen.ecommerce_platform.common.exception.error.ExceptionErrorMessages.*;
import static com.namnguyen.ecommerce_platform.product.error.ProductErrorMessages.PRODUCT_HAS_BEEN_MODIFIED;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private void logClientError(
            HttpStatus status,
            Exception ex,
            HttpServletRequest request
    ) {
        log.warn(
                "Request failed status={} method={} path={} exception={}",
                status.value(),
                request.getMethod(),
                request.getRequestURI(),
                ex.getClass().getSimpleName()
        );
    }

    private String resolveFieldErrorMessage(FieldError fieldError) {
        if ("typeMismatch".equals(fieldError.getCode())) {
            return invalidParameter(fieldError.getField());
        }

        return fieldError.getDefaultMessage();
    }

    private String resolveInvalidJsonFieldName(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getCause();

        if (cause instanceof InvalidFormatException invalidFormatException
                && !invalidFormatException.getPath().isEmpty()) {
            var path = invalidFormatException.getPath();
            var fieldReference = path.get(path.size() - 1);

            if (fieldReference.getPropertyName() != null) {
                return fieldReference.getPropertyName();
            }
        }

        return "requestBody";
    }

    private String resolveInvalidJsonFieldMessage(
            HttpMessageNotReadableException ex,
            String fieldName
    ) {
        Throwable cause = ex.getCause();

        if (cause instanceof InvalidFormatException invalidFormatException) {
            Class<?> targetType = invalidFormatException.getTargetType();

            if (targetType != null && targetType.isEnum()) {
                return invalidEnumValue(
                        invalidFormatException.getValue(),
                        fieldName,
                        targetType.getEnumConstants()
                );
            }
        }

        return invalidParameter(fieldName);
    }

    private String resolveParameterName(MethodParameter parameter) {
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        if (header != null) {
            String headerName = !header.name().isEmpty() ? header.name() : header.value();
            if (!headerName.isEmpty()) {
                return headerName;
            }
        }

        return parameter.getParameterName();
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<ValidationErrorResponse> handleBindException(
            BindException ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        log.warn(
                "Request validation failed status={} method={} path={} fieldErrorCount={}",
                status.value(),
                request.getMethod(),
                request.getRequestURI(),
                ex.getBindingResult().getFieldErrorCount()
        );

        Map<String, List<String>> fieldsErrors = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .collect(Collectors.groupingBy(
                        FieldError::getField,
                        Collectors.mapping(this::resolveFieldErrorMessage, Collectors.toList())
                ));

        return ResponseEntity.status(status)
                .body(new ValidationErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        VALIDATION_FAILED,
                        request.getRequestURI(),
                        fieldsErrors
                ));
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiErrorResponse> handleBadCredentialsException(BadCredentialsException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.UNAUTHORIZED;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        INVALID_CREDENTIALS,
                        request.getRequestURI()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoResourceFoundException(NoResourceFoundException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.NOT_FOUND;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateResourceException(DuplicateResourceException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ValidationErrorResponse> handleMethodArgumentNotValidException(MethodArgumentNotValidException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        log.warn(
                "Request argument validation failed status={} method={} path={} fieldErrorCount={}",
                status.value(),
                request.getMethod(),
                request.getRequestURI(),
                ex.getBindingResult().getFieldErrorCount()
        );

        Map<String, List<String>> fieldErrors = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .collect(Collectors.groupingBy(
                        FieldError::getField,
                        Collectors.mapping(this::resolveFieldErrorMessage,
                                Collectors.toList())
                ));

        return ResponseEntity.status(status)
                .body(new ValidationErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        VALIDATION_FAILED,
                        request.getRequestURI(),
                        fieldErrors));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ValidationErrorResponse> handleHandlerMethodValidationException(HandlerMethodValidationException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        Map<String, List<String>> fieldErrors = new LinkedHashMap<>();

        ex.getBeanResults().forEach(beanResult ->
                beanResult.getFieldErrors().forEach(fieldError ->
                        fieldErrors.computeIfAbsent(fieldError.getField(), k -> new ArrayList<>())
                                .add(resolveFieldErrorMessage(fieldError))));

        ex.getValueResults().forEach(valueResult -> {
            String name = resolveParameterName(valueResult.getMethodParameter());
            fieldErrors.computeIfAbsent(name, k -> new ArrayList<>()).add(invalidParameter(name));
        });

        return ResponseEntity.status(status)
                .body(new ValidationErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        VALIDATION_FAILED,
                        request.getRequestURI(),
                        fieldErrors));
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ResponseEntity<ApiErrorResponse> handleInsufficientStockException(InsufficientStockException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(ProductVersionConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleProductVersionConflictException(ProductVersionConflictException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleObjectOptimisticLockingFailureException(ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        PRODUCT_HAS_BEEN_MODIFIED,
                        request.getRequestURI()));
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ApiErrorResponse> handlePessimisticLockingFailureException(PessimisticLockingFailureException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.CONFLICT;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        REQUEST_CONFLICT_TRY_AGAIN,
                        request.getRequestURI()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolationException(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        boolean isUniqueViolation = ex.getMostSpecificCause() instanceof SQLException sqlEx
                && UNIQUE_VIOLATION_SQL_STATE.equals(sqlEx.getSQLState());

        if (!isUniqueViolation) {
            return handleException(ex, request);
        }

        HttpStatus status = HttpStatus.CONFLICT;
        logClientError(status, ex, request);
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        RESOURCE_ALREADY_EXISTS,
                        request.getRequestURI()));
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleIdempotencyConflictException(
            IdempotencyConflictException ex, HttpServletRequest request) {

        HttpStatus status = HttpStatus.CONFLICT;
        logClientError(status, ex, request);
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(IdempotencyKeyMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleIdempotencyKeyMismatchException(
            IdempotencyKeyMismatchException ex, HttpServletRequest request) {

        HttpStatus status = HttpStatus.UNPROCESSABLE_CONTENT;
        logClientError(status, ex, request);
        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(InvalidOrderStateException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidOrderStateException(InvalidOrderStateException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(InvalidCartStateException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidCartStateException(InvalidCartStateException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(InvalidQuantityException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidQuantityException(InvalidQuantityException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(InvalidOrderException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidOrderException(InvalidOrderException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(InvalidPaymentStateException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidPaymentStateException(InvalidPaymentStateException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(AuthorizationDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthorizationDeniedException(AuthorizationDeniedException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.FORBIDDEN;

        logClientError(status, ex, request);

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        ex.getMessage(),
                        request.getRequestURI()));
    }


    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        String message;

        if (ex.getRequiredType() != null && ex.getRequiredType().isEnum()) {
            message = invalidEnumValue(
                    ex.getValue(),
                    ex.getName(),
                    ex.getRequiredType().getEnumConstants()
            );
        } else {
            message = invalidParameter(ex.getName());
        }

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        message,
                        request.getRequestURI()));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ValidationErrorResponse> handleMissingServletRequestParameterException(MissingServletRequestParameterException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        Map<String, List<String>> fieldErrors = Map.of(
          ex.getParameterName(),
          List.of(invalidParameter(ex.getParameterName()))
        );

        return ResponseEntity.status(status)
                .body(new ValidationErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        VALIDATION_FAILED,
                        request.getRequestURI(),
                        fieldErrors));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ValidationErrorResponse> handleMissingRequestHeaderException(MissingRequestHeaderException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        Map<String, List<String>> fieldErrors = Map.of(
                ex.getHeaderName(),
                List.of(invalidParameter(ex.getHeaderName()))
        );

        return ResponseEntity.status(status)
                .body(new ValidationErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        VALIDATION_FAILED,
                        request.getRequestURI(),
                        fieldErrors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ValidationErrorResponse> handleHttpMessageNotReadableException(
            HttpMessageNotReadableException ex,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.BAD_REQUEST;

        logClientError(status, ex, request);

        String fieldName = resolveInvalidJsonFieldName(ex);

        Map<String, List<String>> fieldErrors = Map.of(
                fieldName,
                List.of(resolveInvalidJsonFieldMessage(ex, fieldName))
        );

        return ResponseEntity.status(status)
                .body(new ValidationErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        VALIDATION_FAILED,
                        request.getRequestURI(),
                        fieldErrors
                ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleException(Exception ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;

        log.error(
                "Unexpected server error method={} path={}",
                request.getMethod(),
                request.getRequestURI(),
                ex
        );

        return ResponseEntity.status(status)
                .body(new ApiErrorResponse(
                        LocalDateTime.now(),
                        status.value(),
                        status.getReasonPhrase(),
                        UNEXPECTED_ERROR,
                        request.getRequestURI()));
    }
}
