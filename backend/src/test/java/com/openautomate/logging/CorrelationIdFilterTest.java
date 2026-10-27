package com.openautomate.logging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdFilterTest {

    private CorrelationIdFilter filter;

    @BeforeEach
    void setUp() {
        filter = new CorrelationIdFilter();
        LoggingContext.clear();
    }

    @AfterEach
    void tearDown() {
        LoggingContext.clear();
    }

    @Test
    @DisplayName("Incoming valid X-Correlation-ID header is preserved and echoed in response")
    void preservesValidIncomingCorrelationId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.CORRELATION_ID_HEADER, "test-corr-456");
        MockHttpServletResponse response = new MockHttpServletResponse();

        final String[] inFlightContext = new String[1];
        MockFilterChain filterChain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                inFlightContext[0] = LoggingContext.getCorrelationId();
            }
        };

        filter.doFilterInternal(request, response, filterChain);

        assertThat(inFlightContext[0]).isEqualTo("test-corr-456");
        assertThat(response.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).isEqualTo("test-corr-456");
        // Must be cleared after request completion
        assertThat(LoggingContext.getCorrelationId()).isNull();
    }

    @Test
    @DisplayName("Fallback to X-Request-ID when X-Correlation-ID is absent")
    void fallbackToRequestIdHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.REQUEST_ID_HEADER, "req-789-abc");
        MockHttpServletResponse response = new MockHttpServletResponse();

        final String[] inFlightContext = new String[1];
        MockFilterChain filterChain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                inFlightContext[0] = LoggingContext.getCorrelationId();
            }
        };

        filter.doFilterInternal(request, response, filterChain);

        assertThat(inFlightContext[0]).isEqualTo("req-789-abc");
        assertThat(response.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).isEqualTo("req-789-abc");
        assertThat(LoggingContext.getCorrelationId()).isNull();
    }

    @Test
    @DisplayName("Missing header generates valid UUID and attaches to response")
    void missingHeaderGeneratesUuid() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        final String[] inFlightContext = new String[1];
        MockFilterChain filterChain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                inFlightContext[0] = LoggingContext.getCorrelationId();
            }
        };

        filter.doFilterInternal(request, response, filterChain);

        assertThat(inFlightContext[0]).isNotNull();
        assertThat(UUID.fromString(inFlightContext[0])).isNotNull();
        assertThat(response.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).isEqualTo(inFlightContext[0]);
        assertThat(LoggingContext.getCorrelationId()).isNull();
    }

    @Test
    @DisplayName("CRLF header injection candidate is replaced with secure UUID")
    void crlfInjectionHeaderIsSanitized() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CorrelationIdFilter.CORRELATION_ID_HEADER, "attack\r\nSet-Cookie: session=evil");
        MockHttpServletResponse response = new MockHttpServletResponse();

        final String[] inFlightContext = new String[1];
        MockFilterChain filterChain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                inFlightContext[0] = LoggingContext.getCorrelationId();
            }
        };

        filter.doFilterInternal(request, response, filterChain);

        assertThat(inFlightContext[0]).isNotNull();
        assertThat(inFlightContext[0]).doesNotContain("\r");
        assertThat(inFlightContext[0]).doesNotContain("\n");
        assertThat(inFlightContext[0]).doesNotContain("Set-Cookie");
        assertThat(UUID.fromString(inFlightContext[0])).isNotNull();
        assertThat(response.getHeader(CorrelationIdFilter.CORRELATION_ID_HEADER)).isEqualTo(inFlightContext[0]);
        assertThat(LoggingContext.getCorrelationId()).isNull();
    }
}
