package com.openautomate.config.observability;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.api.logs.Severity;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporter;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Configures live OpenTelemetry OTLP/HTTP trace and structured log export to Grafana Alloy (:4318).
 * Disabled cleanly in tests when OTEL_EXPORTER_OTLP_ENDPOINT is unset or blank.
 */
@Configuration
public class OtlpTelemetryConfiguration {

    private static final Logger log = LoggerFactory.getLogger(OtlpTelemetryConfiguration.class);
    private static final String APPENDER_NAME = "OpenAutomateOtlpLogAppender";
    private static final Pattern EXECUTION_URI_PATTERN = Pattern.compile("/api/v1/(?:executions|grid/assignments)/([^/]+)");
    private static final TextMapGetter<HttpServletRequest> SERVLET_HEADER_GETTER = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(HttpServletRequest carrier) {
            return carrier != null ? java.util.Collections.list(carrier.getHeaderNames()) : java.util.List.of();
        }

        @Override
        public String get(HttpServletRequest carrier, String key) {
            return carrier != null && key != null ? carrier.getHeader(key) : null;
        }
    };

    @Value("${openautomate.telemetry.otlp.endpoint:${OTEL_EXPORTER_OTLP_ENDPOINT:}}")
    private String otlpEndpoint;

    @Value("${OTEL_SERVICE_NAME:openautomate-control-plane}")
    private String serviceName;

    @Value("${openautomate.telemetry.environment:${OPENAUTOMATE_ENVIRONMENT:production}}")
    private String environment;

    @Value("${openautomate.telemetry.release-id:${RELEASE_ID:unreleased}}")
    private String releaseId;

    @Value("${OTEL_RESOURCE_ATTRIBUTES:}")
    private String rawResourceAttributes;

    private volatile SdkTracerProvider tracerProvider;
    private volatile SdkLoggerProvider loggerProvider;
    private volatile OpenTelemetry openTelemetry = OpenTelemetry.noop();
    private volatile Tracer tracer;

    @Bean
    public OpenTelemetry openTelemetry() {
        String endpoint = normalizeEndpoint(otlpEndpoint);
        if (endpoint == null) {
            log.info("OTEL_EXPORTER_OTLP_ENDPOINT is unset; Control Plane OTLP export disabled.");
            this.openTelemetry = OpenTelemetry.noop();
            this.tracer = this.openTelemetry.getTracer("com.openautomate.controlplane");
            return this.openTelemetry;
        }

        String effectiveReleaseId = resolveReleaseId();
        Resource resource = buildResource(effectiveReleaseId);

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
                .setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
                .build();

        this.openTelemetry = sdk;
        this.tracer = sdk.getTracer("com.openautomate.controlplane", "0.1.0-SNAPSHOT");

        attachLog4j2OtlpAppender(this.loggerProvider, effectiveReleaseId);
        log.info("Initialized Control Plane OTLP HTTP telemetry pipeline to {} (service={}, environment={}, release_id={})",
                endpoint, serviceName, environment, effectiveReleaseId);
        return sdk;
    }

    @Bean
    public Tracer controlPlaneTracer(OpenTelemetry otel) {
        return otel.getTracer("com.openautomate.controlplane", "0.1.0-SNAPSHOT");
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 10)
    public OncePerRequestFilter otlpHttpRequestTracingFilter(Tracer controlPlaneTracer) {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
                    throws ServletException, IOException {
                if (tracerProvider == null) {
                    filterChain.doFilter(request, response);
                    return;
                }

                String uri = request.getRequestURI();
                boolean isRoutineHealthProbe = uri != null && (uri.startsWith("/actuator/health") || uri.equals("/healthz"));
                String spanName = request.getMethod() + " " + (uri != null ? uri : "/");

                Context extractedParent = W3CTraceContextPropagator.getInstance().extract(
                        Context.root(),
                        request,
                        SERVLET_HEADER_GETTER
                );

                var spanBuilder = controlPlaneTracer.spanBuilder(spanName)
                        .setParent(extractedParent)
                        .setSpanKind(SpanKind.SERVER)
                        .setAttribute("http.request.method", request.getMethod())
                        .setAttribute("url.path", uri != null ? uri : "/")
                        .setAttribute("openautomate.release_id", resolveReleaseId())
                        .setAttribute("openautomate.retain", !isRoutineHealthProbe);

                if (uri != null) {
                    Matcher m = EXECUTION_URI_PATTERN.matcher(uri);
                    if (m.find()) {
                        spanBuilder.setAttribute("openautomate.execution_id", m.group(1));
                    }
                }

                Span span = spanBuilder.startSpan();
                SpanContext ctx = span.getSpanContext();
                String prevTraceId = MDC.get("trace_id");
                String prevSpanId = MDC.get("span_id");
                if (ctx.isValid()) {
                    MDC.put("trace_id", ctx.getTraceId());
                    MDC.put("span_id", ctx.getSpanId());
                }

                try (Scope ignored = span.makeCurrent()) {
                    filterChain.doFilter(request, response);
                    int status = response.getStatus();
                    span.setAttribute("http.response.status_code", status);
                    if (status >= 500) {
                        span.setStatus(StatusCode.ERROR, "HTTP " + status);
                        span.setAttribute("openautomate.retain", true);
                    }
                } catch (Throwable t) {
                    span.recordException(t);
                    span.setStatus(StatusCode.ERROR, t.getMessage());
                    span.setAttribute("openautomate.retain", true);
                    throw t;
                } finally {
                    span.end();
                    restoreMdc("trace_id", prevTraceId);
                    restoreMdc("span_id", prevSpanId);
                }
            }
        };
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(100)
    public void emitStartupTelemetry() {
        if (tracerProvider == null || loggerProvider == null) {
            return;
        }
        String effectiveReleaseId = resolveReleaseId();
        Tracer t = this.tracer != null ? this.tracer : openTelemetry.getTracer("com.openautomate.controlplane");
        Span span = t.spanBuilder("control-plane.startup")
                .setSpanKind(SpanKind.INTERNAL)
                .setAttribute("openautomate.release_id", effectiveReleaseId)
                .setAttribute("deployment.environment", environment)
                .setAttribute("openautomate.retain", true)
                .startSpan();
        try (Scope ignored = span.makeCurrent()) {
            log.info("OpenAutomate Control Plane ready release_id={} environment={} service={}",
                    effectiveReleaseId, environment, serviceName);
        } finally {
            span.end();
        }
        tracerProvider.forceFlush().join(3, TimeUnit.SECONDS);
        loggerProvider.forceFlush().join(3, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void shutdownTelemetry() {
        if (LogManager.getContext(false) instanceof LoggerContext ctx) {
            LoggerConfig root = ctx.getConfiguration().getRootLogger();
            root.removeAppender(APPENDER_NAME);
            ctx.updateLoggers();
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

    private void attachLog4j2OtlpAppender(SdkLoggerProvider sdkLoggerProvider, String effectiveReleaseId) {
        if (!(LogManager.getContext(false) instanceof LoggerContext ctx)) {
            return;
        }
        org.apache.logging.log4j.core.config.Configuration config = ctx.getConfiguration();
        LoggerConfig rootConfig = config.getRootLogger();
        rootConfig.removeAppender(APPENDER_NAME);

        io.opentelemetry.api.logs.Logger otelLogger = sdkLoggerProvider.get("com.openautomate.controlplane");

        AbstractAppender appender = new AbstractAppender(APPENDER_NAME, null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                String loggerName = event.getLoggerName();
                if (loggerName != null && (loggerName.startsWith("io.opentelemetry")
                        || loggerName.startsWith("okhttp3"))) {
                    return;
                }

                String levelStr = event.getLevel() != null ? event.getLevel().name() : "INFO";
                String msg = event.getMessage() != null ? event.getMessage().getFormattedMessage() : "";
                String traceId = event.getContextData().getValue("trace_id");
                if (traceId == null || traceId.isBlank()) {
                    SpanContext current = Span.current().getSpanContext();
                    if (current.isValid()) {
                        traceId = current.getTraceId();
                    }
                }
                String spanId = event.getContextData().getValue("span_id");
                String corrId = event.getContextData().getValue("correlationId");
                String projId = event.getContextData().getValue("projectId");
                String execId = event.getContextData().getValue("executionId");

                String jsonBody = formatJsonLogBody(
                        Instant.ofEpochMilli(event.getTimeMillis()).toString(),
                        levelStr,
                        serviceName,
                        environment,
                        effectiveReleaseId,
                        loggerName,
                        event.getThreadName(),
                        msg,
                        traceId,
                        spanId,
                        corrId,
                        projId,
                        execId,
                        event.getThrown()
                );

                LogRecordBuilder record = otelLogger.logRecordBuilder()
                        .setTimestamp(Instant.ofEpochMilli(event.getTimeMillis()))
                        .setSeverity(mapSeverity(event.getLevel()))
                        .setSeverityText(levelStr)
                        .setContext(Context.current())
                        .setBody(jsonBody)
                        .setAttribute(AttributeKey.stringKey("service"), serviceName)
                        .setAttribute(AttributeKey.stringKey("container"), "openautomate-control-plane")
                        .setAttribute(AttributeKey.stringKey("environment"), environment)
                        .setAttribute(AttributeKey.stringKey("level"), levelStr)
                        .setAttribute(AttributeKey.stringKey("openautomate.release_id"), effectiveReleaseId);

                if (projId != null && !projId.isBlank()) {
                    record.setAttribute(AttributeKey.stringKey("project_id"), projId);
                }
                if (execId != null && !execId.isBlank()) {
                    record.setAttribute(AttributeKey.stringKey("execution_id"), execId);
                }
                record.emit();
            }
        };
        appender.start();
        config.addAppender(appender);
        rootConfig.addAppender(appender, Level.INFO, null);
        ctx.updateLoggers();
    }

    private Resource buildResource(String effectiveReleaseId) {
        AttributesBuilder attrs = Attributes.builder()
                .put(AttributeKey.stringKey("service.name"), serviceName)
                .put(AttributeKey.stringKey("container"), "openautomate-control-plane")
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

    private static void restoreMdc(String key, String prev) {
        if (prev == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, prev);
        }
    }

    private static Severity mapSeverity(Level level) {
        if (level == null) {
            return Severity.INFO;
        }
        if (level.isMoreSpecificThan(Level.FATAL)) {
            return Severity.FATAL;
        }
        if (level.isMoreSpecificThan(Level.ERROR)) {
            return Severity.ERROR;
        }
        if (level.isMoreSpecificThan(Level.WARN)) {
            return Severity.WARN;
        }
        if (level.isMoreSpecificThan(Level.INFO)) {
            return Severity.INFO;
        }
        if (level.isMoreSpecificThan(Level.DEBUG)) {
            return Severity.DEBUG;
        }
        return Severity.TRACE;
    }

    private static String formatJsonLogBody(String timestamp, String level, String service, String env,
                                            String relId, String loggerName, String threadName, String message,
                                            String traceId, String spanId, String corrId, String projId,
                                            String execId, Throwable thrown) {
        StringBuilder sb = new StringBuilder(256);
        sb.append("{\"timestamp\":\"");
        appendJsonEscaped(sb, timestamp);
        sb.append("\",\"level\":\"");
        appendJsonEscaped(sb, level);
        sb.append("\",\"service\":\"");
        appendJsonEscaped(sb, service);
        sb.append("\",\"environment\":\"");
        appendJsonEscaped(sb, env);
        sb.append("\",\"release_id\":\"");
        appendJsonEscaped(sb, relId);
        sb.append("\",\"logger\":\"");
        appendJsonEscaped(sb, loggerName != null ? loggerName : "");
        sb.append("\",\"thread\":\"");
        appendJsonEscaped(sb, threadName != null ? threadName : "");
        sb.append("\",\"message\":\"");
        appendJsonEscaped(sb, message != null ? message : "");
        sb.append("\"");
        if (traceId != null && !traceId.isBlank()) {
            sb.append(",\"trace_id\":\"");
            appendJsonEscaped(sb, traceId);
            sb.append("\"");
        }
        if (spanId != null && !spanId.isBlank()) {
            sb.append(",\"span_id\":\"");
            appendJsonEscaped(sb, spanId);
            sb.append("\"");
        }
        if (corrId != null && !corrId.isBlank()) {
            sb.append(",\"correlationId\":\"");
            appendJsonEscaped(sb, corrId);
            sb.append("\"");
        }
        if (projId != null && !projId.isBlank()) {
            sb.append(",\"projectId\":\"");
            appendJsonEscaped(sb, projId);
            sb.append("\"");
        }
        if (execId != null && !execId.isBlank()) {
            sb.append(",\"executionId\":\"");
            appendJsonEscaped(sb, execId);
            sb.append("\"");
        }
        if (thrown != null) {
            StringWriter sw = new StringWriter();
            thrown.printStackTrace(new PrintWriter(sw));
            String stack = sw.toString();
            if (stack.length() > 2048) {
                stack = stack.substring(0, 2048);
            }
            sb.append(",\"exception\":\"");
            appendJsonEscaped(sb, thrown.getClass().getName());
            sb.append("\",\"stackTrace\":\"");
            appendJsonEscaped(sb, stack);
            sb.append("\"");
        }
        sb.append('}');
        return sb.toString();
    }

    private static void appendJsonEscaped(StringBuilder sb, String s) {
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

