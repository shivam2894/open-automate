package com.openautomate.worker.telemetry;

import io.opentelemetry.sdk.trace.data.SpanData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory execution trace span buffer.
 * Bounded to a maximum of 1,000 spans per execution session.
 * If exceeded, drops intermediate non-root spans using ring-buffer semantics,
 * retaining the first 100 setup spans and last 900 concluding spans, flagging truncation.
 */
public class ExecutionSpanBuffer {

    private static final Logger log = LoggerFactory.getLogger(ExecutionSpanBuffer.class);
    public static final int MAX_SPANS_PER_SESSION = 1000;
    public static final int HEAD_SPANS_RETAINED = 100;
    public static final int TAIL_SPANS_RETAINED = 900;

    private final Map<String, SessionSpanCollector> sessionBuffers = new ConcurrentHashMap<>();

    public void recordSpan(String executionId, SpanData span) {
        if (executionId == null || span == null) {
            return;
        }
        sessionBuffers.computeIfAbsent(executionId, id -> new SessionSpanCollector())
                .addSpan(span);
    }

    public List<SpanData> drainSpans(String executionId) {
        if (executionId == null) {
            return Collections.emptyList();
        }
        SessionSpanCollector collector = sessionBuffers.remove(executionId);
        if (collector == null) {
            return Collections.emptyList();
        }
        return collector.getSpans();
    }

    public boolean isTruncated(String executionId) {
        SessionSpanCollector collector = sessionBuffers.get(executionId);
        return collector != null && collector.isTruncated();
    }

    public void clear(String executionId) {
        if (executionId != null) {
            sessionBuffers.remove(executionId);
        }
    }

    public static class SessionSpanCollector {
        private final List<SpanData> headSpans = new ArrayList<>(HEAD_SPANS_RETAINED);
        private final List<SpanData> ringSpans = new ArrayList<>(TAIL_SPANS_RETAINED);
        private int totalCount = 0;
        private boolean truncated = false;

        public synchronized void addSpan(SpanData span) {
            totalCount++;
            if (headSpans.size() < HEAD_SPANS_RETAINED) {
                headSpans.add(span);
            } else {
                if (ringSpans.size() < TAIL_SPANS_RETAINED) {
                    ringSpans.add(span);
                } else {
                    // FIFO drop oldest in tail ring
                    truncated = true;
                    ringSpans.remove(0);
                    ringSpans.add(span);
                }
            }
        }

        public synchronized List<SpanData> getSpans() {
            List<SpanData> combined = new ArrayList<>(headSpans.size() + ringSpans.size());
            combined.addAll(headSpans);
            combined.addAll(ringSpans);
            return combined;
        }

        public synchronized boolean isTruncated() {
            return truncated;
        }

        public synchronized int getTotalCount() {
            return totalCount;
        }
    }
}

