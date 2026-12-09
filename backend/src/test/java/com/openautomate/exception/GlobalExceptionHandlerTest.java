package com.openautomate.exception;

import com.openautomate.dto.ApiErrorResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("5xx exceptions never expose raw technical or server exception messages to frontend")
    void serverErrorsReturnMeaningfulUserMessage() {
        ResponseEntity<ApiErrorResponse> gitRes = handler.handleGitOperationException(
                new GitOperationException("org.eclipse.jgit.api.errors.TransportException: /data/open-automate/projects/123: auth fail")
        );
        assertThat(gitRes.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(gitRes.getBody()).isNotNull();
        assertThat(gitRes.getBody().getMessage())
                .isEqualTo("A Git operation failed on the server. Please verify your repository settings and try again.");

        ResponseEntity<ApiErrorResponse> fsRes = handler.handleFilesystemOperation(
                new FilesystemOperationException("java.io.IOException: Permission denied on /data/open-automate")
        );
        assertThat(fsRes.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(fsRes.getBody()).isNotNull();
        assertThat(fsRes.getBody().getMessage())
                .isEqualTo("A file storage error occurred on the server. Please try again.");

        ResponseEntity<ApiErrorResponse> genericRes = handler.handleGenericException(
                new NullPointerException("Cannot invoke \"String.trim()\" because \"s\" is null")
        );
        assertThat(genericRes.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(genericRes.getBody()).isNotNull();
        assertThat(genericRes.getBody().getMessage())
                .isEqualTo("An unexpected internal error occurred while processing the request.");
    }

    @Test
    @DisplayName("4xx exceptions sanitize raw technical messages while preserving clean domain validation messages")
    void clientErrorsSanitizeTechnicalDetailsAndPreserveDomainMessages() {
        ResponseEntity<ApiErrorResponse> raw4xx = handler.handleIllegalArgument(
                new IllegalArgumentException("java.lang.IllegalArgumentException: invalid UUID at /data/open-automate/tmp")
        );
        assertThat(raw4xx.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(raw4xx.getBody()).isNotNull();
        assertThat(raw4xx.getBody().getMessage())
                .isEqualTo("Invalid request input. Please check your values and try again.");

        ResponseEntity<ApiErrorResponse> clean4xx = handler.handleValidationExceptions(
                new ProjectValidationException("Project name must not be blank")
        );
        assertThat(clean4xx.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(clean4xx.getBody()).isNotNull();
        assertThat(clean4xx.getBody().getMessage()).isEqualTo("Project name must not be blank");

        ResponseEntity<ApiErrorResponse> conflictRes = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("could not execute statement [ERROR: duplicate key value violates unique constraint]")
        );
        assertThat(conflictRes.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(conflictRes.getBody()).isNotNull();
        assertThat(conflictRes.getBody().getMessage())
                .isEqualTo("This action conflicts with an existing record. Please check for duplicates and try again.");

        ResponseEntity<ApiErrorResponse> rse500 = handler.handleResponseStatusException(
                new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Raw internal failure: javax.crypto.BadPaddingException")
        );
        assertThat(rse500.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(rse500.getBody()).isNotNull();
        assertThat(rse500.getBody().getMessage())
                .isEqualTo("An unexpected error occurred on the server. Please try again.");
    }
}
