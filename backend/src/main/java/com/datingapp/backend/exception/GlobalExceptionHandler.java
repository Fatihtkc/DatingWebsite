package com.datingapp.backend.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import java.sql.SQLException;
import java.util.Map;
import java.util.LinkedHashMap;

import java.time.LocalDateTime;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler{

    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleUserNotFound(UserNotFoundException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", ex.getMessage(), request);
    }

    @ExceptionHandler(UniqueConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleUniqueConstraintViolation(UniqueConstraintViolationException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.CONFLICT, "DUPLICATE_RESOURCE", ex.getMessage(), request);
    }

    @ExceptionHandler(ContentPolicyViolationException.class)
    public ResponseEntity<ErrorResponse> handleContentPolicyViolation(ContentPolicyViolationException ex, HttpServletRequest request){

        return buildResponse( HttpStatus.UNPROCESSABLE_ENTITY, "CONTENT_POLICY_VIOLATION", ex.getMessage(), request);
    }

    @ExceptionHandler(DeviceProofRequiredException.class)
    public ResponseEntity<ErrorResponse> handleDeviceProofRequired(DeviceProofRequiredException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.PRECONDITION_REQUIRED, "DEVICE_PROOF_REQUIRED", ex.getMessage(), request);
    }

    @ExceptionHandler(PushUnavailableException.class)
    public ResponseEntity<ErrorResponse> handlePushUnavailable(PushUnavailableException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, "PUSH_UNAVAILABLE", ex.getMessage(), request);
    }

    @ExceptionHandler(MessagingRefusedException.class)
    public ResponseEntity<ErrorResponse> handleMessagingRefused(MessagingRefusedException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.FORBIDDEN, "MESSAGING_NOT_ALLOWED", ex.getMessage(), request);
    }

    @ExceptionHandler(CodedException.class)
    public ResponseEntity<ErrorResponse> handleCoded(CodedException ex, HttpServletRequest request){

        return buildResponse(ex.getStatus(), ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(TooManyLoginAttemptsException.class)
    public ResponseEntity<ErrorResponse> handleTooManyLoginAttempts(TooManyLoginAttemptsException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_LOGIN_ATTEMPTS", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidOtpException.class)
    public ResponseEntity<ErrorResponse> handleInvalidOtp(InvalidOtpException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.UNAUTHORIZED, "INVALID_OTP", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidTokenTypeException.class)
    public ResponseEntity<ErrorResponse> handleInvalidTokenType(InvalidTokenTypeException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.BAD_REQUEST,"INVALID_TOKEN_TYPE", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidPasswordException.class)
    public ResponseEntity<ErrorResponse> handleInvalidPassword(InvalidPasswordException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD", ex.getMessage(), request);
    }

    /** F12: a 400 written for the user keeps its message (the more specific handler wins over the one below). */
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", ex.getMessage(), request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request is invalid.",request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have permission to perform this action.", request);
    }

    // ------------------------------------------------------------------ authentication (Phase 4)

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCredentials(InvalidCredentialsException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", InvalidCredentialsException.MESSAGE, request);
    }

    @ExceptionHandler(AccountBannedException.class)
    public ResponseEntity<ErrorResponse> handleAccountBanned(AccountBannedException ex, HttpServletRequest request){

        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new ErrorResponse(LocalDateTime.now(), HttpStatus.FORBIDDEN.value(), "ACCOUNT_BANNED",
            ex.getMessage(), request.getRequestURI(), null, ex.getReason() != null ? ex.getReason().name() : null));
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRefreshToken(InvalidRefreshTokenException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", InvalidRefreshTokenException.MESSAGE, request);
    }

    /** Fallback for Spring Security failures not converted by the services: never a 500, never a detail. */
    @ExceptionHandler({BadCredentialsException.class, UsernameNotFoundException.class})
    public ResponseEntity<ErrorResponse> handleSpringAuthenticationFailure(Exception ex, HttpServletRequest request){

        return buildResponse(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", InvalidCredentialsException.MESSAGE, request);
    }

    /** A service-side rule about one field: same body as a failed @Valid, so forms show it next to the field. */
    @ExceptionHandler(FieldValidationException.class)
    public ResponseEntity<ErrorResponse> handleFieldValidation(FieldValidationException ex, HttpServletRequest request){

        Map<String, String> fieldErrors = new LinkedHashMap<>();
        fieldErrors.put(ex.getField(), ex.getMessage());

        ErrorResponse error = new ErrorResponse(
                LocalDateTime.now(), HttpStatus.BAD_REQUEST.value(), "VALIDATION_FAILED",
                "One or more fields are invalid.", request.getRequestURI(), fieldErrors);

        return ResponseEntity.badRequest().body(error);
    }

    // ------------------------------------------------------------------ framework exceptions (root issue F1)

    /** @Min/@Max and similar on @RequestParam / @PathVariable (Spring 6.1+ method validation). */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleMethodValidation(HandlerMethodValidationException ex, HttpServletRequest request){

        Map<String, String> fieldErrors = new LinkedHashMap<>();

        for(ParameterValidationResult result : ex.getParameterValidationResults()){
            if(result instanceof ParameterErrors errors){
                for(FieldError error : errors.getFieldErrors()){
                    fieldErrors.putIfAbsent(error.getField(), messageOrDefault(error.getDefaultMessage()));
                }
                continue;
            }
            String name = parameterName(result.getMethodParameter());
            for(MessageSourceResolvable error : result.getResolvableErrors()){
                fieldErrors.putIfAbsent(name, messageOrDefault(error.getDefaultMessage()));
            }
        }

        ErrorResponse error = new ErrorResponse(
                LocalDateTime.now(), HttpStatus.BAD_REQUEST.value(), "VALIDATION_FAILED",
                "One or more fields are invalid.", request.getRequestURI(), fieldErrors);

        return ResponseEntity.badRequest().body(error);
    }

    /**
     * Keeps the exception's own status: 429 stays TOO_MANY_REQUESTS, 404 stays NOT_FOUND, and so on. The
     * code is the status name. 4xx reasons are written for end users (e.g. OtpSendRateLimiter); 5xx reasons
     * are replaced by a generic text and logged.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatus(ResponseStatusException ex, HttpServletRequest request){

        int value = ex.getStatusCode().value();
        HttpStatus status = HttpStatus.resolve(value);
        String code = status != null ? status.name() : "HTTP_" + value;

        if(value >= 500){
            log.error("Server error status {} at {}", value, request.getRequestURI(), ex);
            return buildResponse(value, code, "An unexpected error occurred.", request);
        }

        String message = ex.getReason() != null && !ex.getReason().isBlank() ? ex.getReason() : "The request could not be completed.";
        return buildResponse(value, code, message, request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE", "The upload is too large.", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "This method is not supported for this path.", request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.NOT_FOUND, "NOT_FOUND", "The requested resource does not exist.", request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "This content type is not supported.", request);
    }

    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    public ResponseEntity<ErrorResponse> handleBadMultipart(Exception ex, HttpServletRequest request){

        return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request contains invalid or missing data.", request);
    }

    /**
     * A database constraint refused the write (unique key, foreign key, NOT NULL). The client gets a generic
     * 409 with no SQL, table or constraint detail. The log gets the path, the constraint name and the SQL
     * state only: the driver's message is left out on purpose because it can quote the offending values
     * (for example "Duplicate entry 'someone@example.com'").
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex, HttpServletRequest request){

        String constraint = null;
        String sqlState = null;
        Integer vendorCode = null;

        for(Throwable cause = ex; cause != null; cause = cause.getCause()){
            if(constraint == null && cause instanceof org.hibernate.exception.ConstraintViolationException hibernate){
                constraint = hibernate.getConstraintName();
            }
            if(sqlState == null && cause instanceof SQLException sql){
                sqlState = sql.getSQLState();
                vendorCode = sql.getErrorCode();
            }
            if(cause.getCause() == cause){
                break;
            }
        }

        log.warn("Data integrity violation at {} {} (constraint: {}, SQL state: {}, vendor code: {})",
                request.getMethod(), request.getRequestURI(), constraint, sqlState, vendorCode);

        return buildResponse(HttpStatus.CONFLICT, "CONFLICT", "The request conflicts with existing data.", request);
    }

    private static String parameterName(MethodParameter parameter){
        RequestParam requestParam = parameter.getParameterAnnotation(RequestParam.class);
        if(requestParam != null && !requestParam.name().isBlank()){
            return requestParam.name();
        }
        PathVariable pathVariable = parameter.getParameterAnnotation(PathVariable.class);
        if(pathVariable != null && !pathVariable.name().isBlank()){
            return pathVariable.name();
        }
        String name = parameter.getParameterName();
        return name != null ? name : "arg" + parameter.getParameterIndex();
    }

    private static String messageOrDefault(String message){
        return message != null ? message : "Invalid value.";
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex, HttpServletRequest request){

        log.error("Unexpected exception at {}", request.getRequestURI(), ex);

        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "An unexpected error occurred.", request);
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String code, String message, HttpServletRequest request){

        return buildResponse(status.value(), code, message, request);
    }

    private ResponseEntity<ErrorResponse> buildResponse(int status, String code, String message, HttpServletRequest request){

        ErrorResponse error = new ErrorResponse(LocalDateTime.now(), status, code, message, request.getRequestURI(), null);

        return ResponseEntity.status(status).body(error);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex, HttpServletRequest request){

        ErrorResponse error = new ErrorResponse(LocalDateTime.now(), HttpStatus.CONFLICT.value(), "CONFLICT", ex.getMessage(), request.getRequestURI(), null);

        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ErrorResponse> handleTooManyRequests(TooManyRequestsException ex, HttpServletRequest request){

        ErrorResponse error = new ErrorResponse(LocalDateTime.now(), HttpStatus.TOO_MANY_REQUESTS.value(), "TOO_MANY_REQUESTS", ex.getMessage(), request.getRequestURI(), null);

        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(error);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFound(ResourceNotFoundException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", ex.getMessage(), request);
    }

    @ExceptionHandler(FileStorageException.class)
    public ResponseEntity<ErrorResponse> handleFileStorageException(FileStorageException ex, HttpServletRequest request){

        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "FILE_STORAGE_ERROR", "A file storage error occurred.", request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request){

        Map<String, String> fieldErrors = new LinkedHashMap<>();

        for(FieldError error : ex.getBindingResult().getFieldErrors()){
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage() != null ? error.getDefaultMessage() : "Invalid value.");
        }

        ErrorResponse error = new ErrorResponse(
                LocalDateTime.now(), HttpStatus.BAD_REQUEST.value(), "VALIDATION_FAILED",
                "One or more fields are invalid.", request.getRequestURI(), fieldErrors);

        return ResponseEntity.badRequest().body(error);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception ex, HttpServletRequest request){

        return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request contains invalid or missing data.", request);
    }
}