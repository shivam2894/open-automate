package com.openautomate.worker.telemetry;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import com.openautomate.worker.config.WorkerProperties;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.api.logs.Severity;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporter;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Configures live OpenTelemetry OTLP/HTTP trace and structured log export for OpenAutomate Grid Workers.
 * Disabled cleanly when OTEL_EXPORTER_OTLP_ENDPOINT is unset or blank (e.g., offline unit tests).
 */
@Configuration
public class WorkerOtlpTelemetryConfiguration {

    private static final Logger log = LoggerFactory.getLogger(WorkerOtlpTelemetryConfiguration.class);
    private static final String APPENDER_NAME = "WorkerOtlpLogAppender";

    @Value("${OTEL_EXPORTER_OTLP_ENDPOINT:}")
    private String otlpEndpoint;

    @Value("${OTEL_SERVICE_NAME:openautomate-worker}")
    private String serviceName;

    @Value("${OPENAUTOMATE_ENVIRONMENT:production}")
    private String environment;

    @Value("${RELEASE_ID:unreleased}")
    private String releaseId;

    @Value("${OTEL_RESOURCE_ATTRIBUTES:}")
    private String rawResourceAttributes;

    private final WorkerProperties workerProperties;
    private volatile SdkTracerProvider tracerProvider;
    private volatile SdkLoggerProvider loggerProvider;
    private volatile Tracer tracer;

    public WorkerOtlpTelemetryConfiguration(WorkerProperties workerProperties) {
        this.workerProperties = workerProperties;
    }

    @Bean
    public OpenTelemetry workerOpenTelemetry() {
        String endpoint = normalizeEndpoint(otlpEndpoint);
        if (endpoint == null) {
            log.info("OTEL_EXPORTER_OTLP_ENDPOINT is unset; Worker OTLP export disabled.");
            OpenTelemetry noop = OpenTelemetry.noop();
            this.tracer = noop.getTracer("com.openautomate.worker");
            return noop;
        }

        String effectiveReleaseId = resolveReleaseId();
        String workerId = workerProperties.getWorkerId();
        Resource resource = buildResource(workerId, effectiveReleaseId);

        OtlpHttpSpanExporter spanExporter = OtlpHttpSpanExporter.builder()
                .setEndpoint(endpoint + "/v1/traces")
                .setTimeout(Duration.ofSeconds(5))
                .build();

        OtlpHttpLogRecordExporter logExporter = OtlpHttpLogRecordExporter.builder()
                .setEndpoint(endpoint + "/v1/logs")
                .setTimeout(Duration.ofSeconds(5))
                .build();

        this.tracerProvider = SdkTracerProvider.builder()
                .setResource(resource)
                .addSpanProcessor(BatchSpanProcessor.builder(spanExporter)
                        .setScheduleDelay(Duration.ofSeconds(2))
                        .setMaxExportBatchSize(256)
                        .build())
                .build();

        this.loggerProvider = SdkLoggerProvider.builder()
                .setResource(resource)
                .addLogRecordProcessor(BatchLogRecordProcessor.builder(logExporter)
                        .setScheduleDelay(Duration.ofSeconds(2))
                        .setMaxExportBatchSize(256)
                        .build())
                .build();

        OpenTelemetrySdk sdk = OpenTelemetrySdk.builder()
                .setTracerProvider(this.tracerProvider)
                .setLoggerProvider(this.loggerProvider)
                .build();

        this.tracer = sdk.getTracer("com.openautomate.worker", "0.1.0-SNAPSHOT");
        attachLogbackOtlpAppender(this.loggerProvider, workerId, effectiveReleaseId);

        log.info("Initialized Worker OTLP HTTP telemetry pipeline to {} (worker_id={}, environment={}, release_id={})",
                endpoint, workerId, environment, effectiveReleaseId);
        return sdk;
    }

    @Bean
    public Tracer workerTracer(OpenTelemetry otel) {
        return otel.getTracer("com.openautomate.worker", "0.1.0-SNAPSHOT");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void emitWorkerStartupTelemetry() {
        if (tracerProvider == null || loggerProvider == null || tracer == null) {
            return;
        }
        String effectiveReleaseId = resolveReleaseId();
        Span span = tracer.spanBuilder("worker.startup")
                .setSpanKind(SpanKind.INTERNAL)
                .setAttribute("openautomate.worker_id", workerProperties.getWorkerId())
                .setAttribute("openautomate.release_id", effectiveReleaseId)
                .setAttribute("openautomate.retain", true)
                .startSpan();
        try (Scope ignored = span.makeCurrent()) {
            log.info("OpenAutomate Grid Worker initialized worker_id={} release_id={} environment={}",
                    workerProperties.getWorkerId(), effectiveReleaseId, environment);
        } finally {
            span.end();
        }
        tracerProvider.forceFlush().join(3, TimeUnit.SECONDS);
        loggerProvider.forceFlush().join(3, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void shutdown() {
        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext lc) {
            ch.qos.logback.classic.Logger root = lc.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            root.detachAppender(APPENDER_NAME);
        }
        if (tracerProvider != null) {
            tracerProvider.forceFlush().join(3, TimeUnit.SECONDS);
            tracerProvider.close();
        }
        if (loggerProvider != null) {
            loggerProvider.forceFlush().join(3, TimeUnit.SECONDS);
            loggerProvider.close();
        }
    }

    private void attachLogbackOtlpAppender(SdkLoggerProvider sdkLoggerProvider, String workerId, String effectiveReleaseId) {
        if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext lc)) {
            return;
        }
        ch.qos.logback.classic.Logger root = lc.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        root.detachAppender(APPENDER_NAME);

        io.opentelemetry.api.logs.Logger otelLogger = sdkLoggerProvider.get("com.openautomate.worker");
        AppenderBase<ILoggingEvent> appender = new AppenderBase<>() {
            @Override
            protected void append(ILoggingEvent event) {
                String loggerName = event.getLoggerName();
                if (loggerName != null && (loggerName.startsWith("io.opentelemetry")
                        || loggerName.startsWith("okhttp3"))) {
                    return;
                }

                String levelStr = event.getLevel() != null ? event.getLevel().toString() : "INFO";
                Map<String, String> mdc = event.getMDCPropertyMap();
                String traceId = mdc != null ? mdc.get("trace_id") : null;
                if (traceId == null || traceId.isBlank()) {
                    SpanContext ctx = Span.current().getSpanContext();
                    if (ctx.isValid()) {
                        traceId = ctx.getTraceId();
                    }
                }
                String spanId = mdc != null ? mdc.get("span_id") : null;
                String execId = mdc != null ? mdc.get("executionId") : null;
                String corrId = mdc != null ? mdc.get("correlationId") : null;
                String stack = event.getThrowableProxy() != null
                        ? ThrowableProxyUtil.asString(event.getThrowableProxy())
                        : null;

                String body = buildJsonBody(
                        Instant.ofEpochMilli(event.getTimeStamp()).toString(),
                        levelStr,
                        "openautomate-worker",
                        workerId,
                        environment,
                        effectiveReleaseId,
                        loggerName,
                        event.getThreadName(),
                        event.getFormattedMessage(),
                        traceId,
                        spanId,
                        corrId,
                        execId,
                        stack
                );

                LogRecordBuilder record = otelLogger.logRecordBuilder()
                        .setTimestamp(Instant.ofEpochMilli(event.getTimeStamp()))
                        .setSeverity(mapSeverity(event.getLevel()))
                        .setSeverityText(levelStr)
                        .setContext(Context.current())
                        .setBody(body)
                        .setAttribute(AttributeKey.stringKey("service"), "openautomate-worker")
                        .setAttribute(AttributeKey.stringKey("container"), serviceName)
                        .setAttribute(AttributeKey.stringKey("worker_id"), workerId)
                        .setAttribute(AttributeKey.stringKey("environment"), environment)
                        .setAttribute(AttributeKey.stringKey("level"), levelStr)
                        .setAttribute(AttributeKey.stringKey("openautomate.release_id"), effectiveReleaseId);

                if (execId != null && !execId.isBlank()) {
                    record.setAttribute(AttributeKey.stringKey("execution_id"), execId);
                }
                record.emit();
            }
        };
        appender.setName(APPENDER_NAME);
        appender.setContext(lc);
        appender.start();
        root.addAppender(appender);
    }

    private Resource buildResource(String workerId, String effectiveReleaseId) {
        AttributesBuilder attrs = Attributes.builder()
                .put(AttributeKey.stringKey("service.name"), "openautomate-worker")
                .put(AttributeKey.stringKey("service.instance.id"), workerId)
                .put(AttributeKey.stringKey("worker.id"), workerId)
                .put(AttributeKey.stringKey("container"), serviceName)
                .put(AttributeKey.stringKey("deployment.environment"), environment)
                .put(AttributeKey.stringKey("openautomate.release_id"), effectiveReleaseId);

        if (rawResourceAttributes != null && !rawResourceAttributes.isBlank()) {
            for (String pair : rawResourceAttributes.split(",")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && eq < pair.length() - 1) {
                    String k = pair.substring(0, eq).trim();
                    String v = pair.substring(eq + 1).trim();
                    if (!k.isEmpty() && !v.isEmpty()) {
                        attrs.put(AttributeKey.stringKey(k), v);
                    }
                }
            }
        }
        return Resource.getDefault().merge(Resource.create(attrs.build()));
    }

    private String resolveReleaseId() {
        if (releaseId != null && !releaseId.isBlank() && !"unreleased".equals(releaseId)) {
            return releaseId.trim();
        }
        if (rawResourceAttributes != null) {
            for (String pair : rawResourceAttributes.split(",")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && "openautomate.release_id".equals(pair.substring(0, eq).trim())) {
                    String val = pair.substring(eq + 1).trim();
                    if (!val.isEmpty()) {
                        return val;
                    }
                }
            }
        }
        return releaseId != null && !releaseId.isBlank() ? releaseId.trim() : "unreleased";
    }

    private static String normalizeEndpoint(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static Severity mapSeverity(Level level) {
        if (level == null) {
            return Severity.INFO;
        }
        return switch (level.toInt()) {
            case Level.ERROR_INT -> Severity.ERROR;
            case Level.WARN_INT -> Severity.WARN;
            case Level.INFO_INT -> Severity.INFO;
            case Level.DEBUG_INT -> Severity.DEBUG;
            default -> Severity.TRACE;
        };
    }

    private static String buildJsonBody(String timestamp, String level, String service, String workerId,
                                        String env, String relId, String loggerName, String threadName,
                                        String message, String traceId, String spanId, String corrId,
                                        String execId, String stack) {
        StringBuilder sb = new StringBuilder(256);
        sb.append("{\"timestamp\":\"");
        appendEscaped(sb, timestamp);
        sb.append("\",\"level\":\"");
        appendEscaped(sb, level);
        sb.append("\",\"service\":\"");
        appendEscaped(sb, service);
        sb.append("\",\"workerId\":\"");
        appendEscaped(sb, workerId);
        sb.append("\",\"environment\":\"");
        appendEscaped(sb, env);
        sb.append("\",\"release_id\":\"");
        appendEscaped(sb, relId);
        sb.append("\",\"logger\":\"");
        appendEscaped(sb, loggerName);
        sb.append("\",\"thread\":\"");
        appendEscaped(sb, threadName);
        sb.append("\",\"message\":\"");
        appendEscaped(sb, message);
        sb.append("\"");
        if (traceId != null && !traceId.isBlank()) {
            sb.append(",\"trace_id\":\"");
            appendEscaped(sb, traceId);
            sb.append("\"");
        }
        if (spanId != null && !spanId.isBlank()) {
            sb.append(",\"span_id\":\"");
            appendEscaped(sb, spanId);
            sb.append("\"");
        }
        if (corrId != null && !corrId.isBlank()) {
            sb.append(",\"correlationId\":\"");
            appendEscaped(sb, corrId);
            sb.append("\"");
        }
        if (execId != null && !execId.isBlank()) {
            sb.append(",\"executionId\":\"");
            appendEscaped(sb, execId);
            sb.append("\"");
        }
        if (stack != null && !stack.isBlank()) {
            String clipped = stack.length() > 2048 ? stack.substring(0, 2048) : stack;
            sb.append(",\"stackTrace\":\"");
            appendEscaped(sb, clipped);
            sb.append("\"");
        }
        sb.append('}');
        return sb.toString();
    }

    private static void appendEscaped(StringBuilder sb, String s) {
        if (s == null) {
            return;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
    }
}

