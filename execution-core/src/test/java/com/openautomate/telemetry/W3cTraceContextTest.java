package com.openautomate.telemetry;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class W3cTraceContextTest {

    @Test
    void parsesAndFormatsValidTraceparent() {
        String tp = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
        assertThat(W3cTraceContext.isValid(tp)).isTrue();
        assertThat(W3cTraceContext.extractTraceId(tp)).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(W3cTraceContext.extractSpanId(tp)).isEqualTo("00f067aa0ba902b7");
        assertThat(W3cTraceContext.parse(tp).isSampled()).isTrue();
        assertThat(W3cTraceContext.format("4bf92f3577b34da6a3ce929d0e0e4736", "00f067aa0ba902b7", true))
                .isEqualTo(tp);
    }

    @Test
    void rejectsMalformedOrAllZeroTraceparent() {
        assertThat(W3cTraceContext.isValid(null)).isFalse();
        assertThat(W3cTraceContext.isValid("invalid")).isFalse();
        assertThat(W3cTraceContext.isValid("00-00000000000000000000000000000000-00f067aa0ba902b7-01")).isFalse();
        assertThat(W3cTraceContext.isValid("00-4bf92f3577b34da6a3ce929d0e0e4736-0000000000000000-01")).isFalse();
        assertThat(W3cTraceContext.isValid("ff-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01")).isFalse();
    }
}
