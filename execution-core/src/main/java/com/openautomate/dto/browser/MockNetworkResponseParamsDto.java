package com.openautomate.dto.browser;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Canonical parameter DTO for MOCK_NETWORK_RESPONSE actions in Phase 10.
 * Decoupled from Playwright runtime and serializable across process boundaries.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MockNetworkResponseParamsDto {

    private String urlPattern;
    private String httpMethod = "*";
    private Integer statusCode = 200;
    private String contentType = "application/json";
    private String responseBody = "";
    private Map<String, String> responseHeaders = new LinkedHashMap<>();

    public MockNetworkResponseParamsDto() {
    }

    public MockNetworkResponseParamsDto(String urlPattern, String httpMethod, Integer statusCode,
                                       String contentType, String responseBody, Map<String, String> responseHeaders) {
        this.urlPattern = urlPattern;
        if (httpMethod != null && !httpMethod.isBlank()) {
            this.httpMethod = httpMethod.trim().toUpperCase();
        }
        if (statusCode != null) {
            this.statusCode = statusCode;
        }
        if (contentType != null && !contentType.isBlank()) {
            this.contentType = contentType.trim();
        }
        if (responseBody != null) {
            this.responseBody = responseBody;
        }
        if (responseHeaders != null) {
            this.responseHeaders = new LinkedHashMap<>(responseHeaders);
        }
    }

    public String getUrlPattern() {
        return urlPattern;
    }

    public void setUrlPattern(String urlPattern) {
        this.urlPattern = urlPattern;
    }

    public String getHttpMethod() {
        return httpMethod != null ? httpMethod : "*";
    }

    public void setHttpMethod(String httpMethod) {
        this.httpMethod = (httpMethod != null && !httpMethod.isBlank()) ? httpMethod.trim().toUpperCase() : "*";
    }

    public Integer getStatusCode() {
        return statusCode != null ? statusCode : 200;
    }

    public void setStatusCode(Integer statusCode) {
        this.statusCode = statusCode != null ? statusCode : 200;
    }

    public String getContentType() {
        return contentType != null ? contentType : "application/json";
    }

    public void setContentType(String contentType) {
        this.contentType = (contentType != null && !contentType.isBlank()) ? contentType.trim() : "application/json";
    }

    public String getResponseBody() {
        return responseBody != null ? responseBody : "";
    }

    public void setResponseBody(String responseBody) {
        this.responseBody = responseBody != null ? responseBody : "";
    }

    public Map<String, String> getResponseHeaders() {
        return responseHeaders != null ? responseHeaders : Collections.emptyMap();
    }

    public void setResponseHeaders(Map<String, String> responseHeaders) {
        this.responseHeaders = responseHeaders != null ? new LinkedHashMap<>(responseHeaders) : new LinkedHashMap<>();
    }
}
