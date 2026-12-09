package com.openautomate.exception;

import com.openautomate.dto.ApiErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final List<Pattern> RAW_TECHNICAL_PATTERNS = List.of(
            Pattern.compile("<!doctype|<html[\\s>]|<head[\\s>]|<body[\\s>]", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(java|javax|jakarta)\\.[a-z0-9_.]+", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\borg\\.(springframework|hibernate|eclipse\\.jgit|postgresql)\\.", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(sqlexception|sqlstate|jdbc|nullpointerexception|illegalargumentexception|illegalstateexception|dataintegrityviolation|constraintviolation)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("could not execute statement|nested exception is", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\n\\s*at\\s+[a-zA-Z0-9_.$<>]+\\s*\\("),
            Pattern.compile("(?:/data/|/var/|/tmp/|/Users/|C:\\\\\\\\)")
    );

    private static boolean isRawTechnicalMessage(String message) {
        if (message == null || message.isBlank()) {
            return true;
        }
        if (message.length() > 220) {
            return true;
        }
        for (Pattern pattern : RAW_TECHNICAL_PATTERNS) {
            if (pattern.matcher(message).find()) {
                return true;
            }
        }
        return false;
    }

    private static String resolveUserMessage(HttpStatus status, String rawMessage, String fallbackUserMessage) {
        if (status.is5xxServerError()) {
            return fallbackUserMessage;
        }
        if (rawMessage == null || rawMessage.isBlank() || isRawTechnicalMessage(rawMessage)) {
            return fallbackUserMessage;
        }
        return rawMessage.trim();
    }

    private ResponseEntity<ApiErrorResponse> buildErrorResponse(
            HttpStatus status,
            String error,
            String rawMessage,
            String fallbackUserMessage,
            Throwable ex
    ) {
        String userMessage = resolveUserMessage(status, rawMessage, fallbackUserMessage);
        String originalMessage = (rawMessage != null && !rawMessage.isBlank())
                ? rawMessage
                : (ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());

        if (status.is5xxServerError()) {
            log.error("[API Error] userMessage=\"{}\" | originalMessage=\"{}\" | status={}",
                    userMessage, originalMessage, status.value(), ex);
        } else {
            log.warn("[API Error] userMessage=\"{}\" | originalMessage=\"{}\" | status={}",
                    userMessage, originalMessage, status.value());
        }

        ApiErrorResponse response = new ApiErrorResponse(
                status.value(),
                error,
                userMessage,
                Instant.now()
        );
        return ResponseEntity.status(status).body(response);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.put(error.getField(), error.getDefaultMessage());
        }
        String userMessage = "Request validation failed on one or more fields";
        log.warn("[API Error] userMessage=\"{}\" | Request validation failed on {} field(s): {}",
                userMessage, errors.size(), errors.keySet());

        ApiErrorResponse response = new ApiErrorResponse(
                HttpStatus.BAD_REQUEST.value(),
                "Validation Failed",
                userMessage,
                Instant.now(),
                errors
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler({ProjectValidationException.class, TestObjectValidationException.class, TestCaseValidationException.class, TestSuiteValidationException.class, ScheduleValidationException.class, WebSpyException.class, WebRecorderException.class, InvalidMembershipOperationException.class, SecurityException.class})
    public ResponseEntity<ApiErrorResponse> handleValidationExceptions(RuntimeException ex) {
        return buildErrorResponse(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                ex.getMessage(),
                "The request could not be processed due to invalid input.",
                ex
        );
    }

    @ExceptionHandler(InvalidGitRevisionException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidGitRevision(InvalidGitRevisionException ex) {
        return buildErrorResponse(
                HttpStatus.BAD_REQUEST,
                "Invalid Git Revision",
                ex.getMessage(),
                "The requested Git revision is invalid or not found.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException ex) {
        return buildErrorResponse(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                ex.getMessage(),
                "One of the request parameters has an invalid format. Please check your input and try again.",
                ex
        );
    }

    @ExceptionHandler({ProjectNotFoundException.class, TestObjectNotFoundException.class, TestCaseNotFoundException.class, TestSuiteNotFoundException.class, ScheduleNotFoundException.class, ExecutionNotFoundException.class, SuiteExecutionNotFoundException.class, WebSpySessionNotFoundException.class, WebRecorderSessionNotFoundException.class, TraceNotFoundException.class, ExtensionPackageNotFoundException.class, java.util.NoSuchElementException.class})
    public ResponseEntity<ApiErrorResponse> handleNotFoundExceptions(Exception ex) {
        return buildErrorResponse(
                HttpStatus.NOT_FOUND,
                "Not Found",
                ex.getMessage(),
                "The requested item could not be found.",
                ex
        );
    }

    @ExceptionHandler(ExtensionPackageException.class)
    public ResponseEntity<ApiErrorResponse> handleExtensionPackageException(ExtensionPackageException ex) {
        return buildErrorResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal Server Error",
                ex.getMessage(),
                "Unable to prepare the browser extension package. Please try again.",
                ex
        );
    }

    @ExceptionHandler({ProjectConflictException.class, TestObjectConflictException.class, TestCaseConflictException.class, TestSuiteConflictException.class, SuiteExecutionConflictException.class, OptimisticLockingConflictException.class})
    public ResponseEntity<ApiErrorResponse> handleConflictExceptions(RuntimeException ex) {
        return buildErrorResponse(
                HttpStatus.CONFLICT,
                "Conflict",
                ex.getMessage(),
                "This operation conflicts with the current state. Please refresh and try again.",
                ex
        );
    }

    @ExceptionHandler(CapacityExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleCapacityExceeded(CapacityExceededException ex) {
        ResponseEntity<ApiErrorResponse> base = buildErrorResponse(
                HttpStatus.TOO_MANY_REQUESTS,
                "Capacity Exceeded",
                ex.getMessage(),
                "The server is currently at capacity. Please wait a moment and try again.",
                ex
        );
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", "30")
                .body(base.getBody());
    }

    @ExceptionHandler(UnprocessableEntityException.class)
    public ResponseEntity<ApiErrorResponse> handleUnprocessableEntity(UnprocessableEntityException ex) {
        return buildErrorResponse(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "Unprocessable Entity",
                ex.getMessage(),
                "The submitted data could not be processed. Please review your inputs and try again.",
                ex
        );
    }

    @ExceptionHandler(PayloadTooLargeException.class)
    public ResponseEntity<ApiErrorResponse> handlePayloadTooLarge(PayloadTooLargeException ex) {
        return buildErrorResponse(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "Payload Too Large",
                ex.getMessage(),
                "The uploaded file or request exceeds the maximum allowed size.",
                ex
        );
    }

    @ExceptionHandler(UploadTokenExpiredException.class)
    public ResponseEntity<ApiErrorResponse> handleUploadTokenExpired(UploadTokenExpiredException ex) {
        return buildErrorResponse(
                HttpStatus.FORBIDDEN,
                "Upload Token Expired",
                ex.getMessage(),
                "Your upload session has expired. Please start the upload again.",
                ex
        );
    }

    @ExceptionHandler(GitConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleGitConflictException(GitConflictException ex) {
        return buildErrorResponse(
                HttpStatus.CONFLICT,
                "Git Conflict",
                ex.getMessage(),
                "A Git conflict was detected. Please resolve any uncommitted changes or merge conflicts and try again.",
                ex
        );
    }

    @ExceptionHandler(GitOperationException.class)
    public ResponseEntity<ApiErrorResponse> handleGitOperationException(GitOperationException ex) {
        return buildErrorResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Git Error",
                ex.getMessage(),
                "A Git operation failed on the server. Please verify your repository settings and try again.",
                ex
        );
    }

    @ExceptionHandler(FilesystemOperationException.class)
    public ResponseEntity<ApiErrorResponse> handleFilesystemOperation(FilesystemOperationException ex) {
        return buildErrorResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Filesystem Error",
                ex.getMessage(),
                "A file storage error occurred on the server. Please try again.",
                ex
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        return buildErrorResponse(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                ex.getMessage(),
                "Invalid request input. Please check your values and try again.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.security.authentication.BadCredentialsException.class)
    public ResponseEntity<ApiErrorResponse> handleBadCredentials(org.springframework.security.authentication.BadCredentialsException ex) {
        return buildErrorResponse(
                HttpStatus.UNAUTHORIZED,
                "Unauthorized",
                ex.getMessage(),
                "Invalid email or password. Please check your credentials and try again.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.security.authentication.LockedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccountLocked(org.springframework.security.authentication.LockedException ex) {
        return buildErrorResponse(
                HttpStatus.LOCKED,
                "Locked",
                ex.getMessage(),
                "Your account is temporarily locked. Please contact an administrator.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.security.authentication.DisabledException.class)
    public ResponseEntity<ApiErrorResponse> handleAccountDisabled(org.springframework.security.authentication.DisabledException ex) {
        return buildErrorResponse(
                HttpStatus.FORBIDDEN,
                "Forbidden",
                ex.getMessage(),
                "Your account is disabled. Please contact an administrator.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(org.springframework.security.access.AccessDeniedException ex) {
        return buildErrorResponse(
                HttpStatus.FORBIDDEN,
                "Forbidden",
                ex.getMessage(),
                "You do not have permission to perform this action.",
                ex
        );
    }

    @ExceptionHandler(DatasetNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleDatasetNotFound(DatasetNotFoundException ex) {
        return buildErrorResponse(
                HttpStatus.NOT_FOUND,
                "Dataset Not Found",
                ex.getMessage(),
                "The requested dataset could not be found.",
                ex
        );
    }

    @ExceptionHandler(DatasetConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleDatasetConflict(DatasetConflictException ex) {
        return buildErrorResponse(
                HttpStatus.CONFLICT,
                "Dataset Conflict",
                ex.getMessage(),
                "A dataset with this name already exists.",
                ex
        );
    }

    @ExceptionHandler(DatasetInUseException.class)
    public ResponseEntity<ApiErrorResponse> handleDatasetInUse(DatasetInUseException ex) {
        return buildErrorResponse(
                HttpStatus.CONFLICT,
                "Dataset In Use",
                ex.getMessage(),
                "This dataset is currently in use by one or more test cases.",
                ex
        );
    }

    @ExceptionHandler(StaleWorkerFencedException.class)
    public ResponseEntity<ApiErrorResponse> handleStaleWorkerFenced(StaleWorkerFencedException ex) {
        return buildErrorResponse(
                HttpStatus.CONFLICT,
                "Worker Fenced",
                ex.getMessage(),
                "This execution lease is no longer active.",
                ex
        );
    }

    @ExceptionHandler(DatabaseClockUnavailableException.class)
    public ResponseEntity<ApiErrorResponse> handleDatabaseClockUnavailable(DatabaseClockUnavailableException ex) {
        return buildErrorResponse(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Service Unavailable",
                ex.getMessage(),
                "The service is temporarily unavailable. Please try again in a moment.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(org.springframework.dao.DataIntegrityViolationException ex) {
        return buildErrorResponse(
                HttpStatus.CONFLICT,
                "Conflict",
                ex.getMessage(),
                "This action conflicts with an existing record. Please check for duplicates and try again.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatusException(org.springframework.web.server.ResponseStatusException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String raw = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        String fallback = status.is5xxServerError()
                ? "An unexpected error occurred on the server. Please try again."
                : "The request could not be completed. Please check your input and try again.";
        return buildErrorResponse(
                status,
                ex.getStatusCode().toString(),
                raw,
                fallback,
                ex
        );
    }

    @ExceptionHandler(DatasetValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleDatasetValidation(DatasetValidationException ex) {
        return buildErrorResponse(
                HttpStatus.BAD_REQUEST,
                "Dataset Validation Error",
                ex.getMessage(),
                "The dataset could not be validated. Please check the file format and contents.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleMaxUploadSizeExceeded(org.springframework.web.multipart.MaxUploadSizeExceededException ex) {
        return buildErrorResponse(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "Payload Too Large",
                ex.getMessage(),
                "Uploaded file exceeds the maximum allowed size.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoResourceFound(org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        return buildErrorResponse(
                HttpStatus.NOT_FOUND,
                "Not Found",
                ex.getMessage(),
                "The requested resource was not found on this server.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodNotSupported(org.springframework.web.HttpRequestMethodNotSupportedException ex) {
        return buildErrorResponse(
                HttpStatus.METHOD_NOT_ALLOWED,
                "Method Not Allowed",
                ex.getMessage(),
                "This action is not supported for the requested endpoint.",
                ex
        );
    }

    @ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestNotUsableException.class)
    public void handleAsyncRequestNotUsable(org.springframework.web.context.request.async.AsyncRequestNotUsableException ex) {
        // Client closed connection mid-stream (e.g. video/webm range seek or modal close); nothing writable remains.
        log.debug("Client aborted streaming response: {}", ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleGenericException(Exception ex) {
        return buildErrorResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal Server Error",
                ex.getMessage(),
                "An unexpected internal error occurred while processing the request.",
                ex
        );
    }
}
