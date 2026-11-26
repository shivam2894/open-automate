package com.openautomate.service.telemetry;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ObservabilityConsistencyTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern STEP_METRIC_PATTERN = Pattern.compile(
            "\\b(openautomate_(?:invocation|condition|retry|loop|step|locator|executions|execution|suite|dispatch|dlq_archival|quota)_[a-zA-Z0-9_]+)\\b");

    @Test
    void dashboardsParseSynchronizeAndReferenceEmittedMicrometerMetrics() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        if (!Files.exists(root.resolve("docker/observability"))) {
            root = root.getParent();
        }

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        PlaywrightStepMetricsService service = new PlaywrightStepMetricsService(registry, null);
        service.initialize();
        PlatformExecutionMetricsService platformService = new PlatformExecutionMetricsService(registry, null);
        platformService.initialize();

        Set<String> emittedMetrics = new HashSet<>();
        for (Meter m : registry.getMeters()) {
            String name = m.getId().getName();
            emittedMetrics.add(name);
            if (m.getId().getType() == Meter.Type.TIMER) {
                emittedMetrics.add(name + "_bucket");
                emittedMetrics.add(name + "_count");
                emittedMetrics.add(name + "_sum");
            }
        }

        List<String> dashboards = List.of(
                "01-platform-executive-slo.json",
                "03-worker-grid-fleet.json",
                "04-postgres-engine.json",
                "07-playwright-automation-steps.json",
                "13-suite-reliability-analytics.json",
                "14-tenant-concurrency-quotas.json"
        );

        for (String file : dashboards) {
            Path dockerPath = root.resolve("docker/observability/grafana/dashboards").resolve(file);
            Path deployPath = root.resolve("deployment/observability/grafana/dashboards").resolve(file);

            String dockerJson = Files.readString(dockerPath);
            String deployJson = Files.readString(deployPath);
            assertThat(deployJson).as("Docker and deployment copy of %s must match", file).isEqualTo(dockerJson);

            JsonNode doc = MAPPER.readTree(dockerJson);
            Set<Integer> panelIds = new HashSet<>();
            for (JsonNode panel : doc.path("panels")) {
                if (panel.hasNonNull("id")) {
                    assertThat(panelIds.add(panel.get("id").asInt()))
                            .as("Duplicate panel ID in %s: %s", file, panel.get("id"))
                            .isTrue();
                }
                for (JsonNode target : panel.path("targets")) {
                    String expr = target.path("expr").asText("");
                    Matcher matcher = STEP_METRIC_PATTERN.matcher(expr);
                    while (matcher.find()) {
                        String metricRef = matcher.group(1);
                        assertThat(emittedMetrics)
                                .as("Metric %s referenced in %s must be emitted by PlaywrightStepMetricsService", metricRef, file)
                                .contains(metricRef);
                    }
                }
            }
        }
    }

    @Test
    void prometheusRulesParseAsValidYaml() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        if (!Files.exists(root.resolve("docker/observability"))) {
            root = root.getParent();
        }
        Yaml yaml = new Yaml();
        for (Path ruleFile : List.of(
                root.resolve("docker/observability/prometheus/rules/alert_rules.yml"),
                root.resolve("docker/observability/prometheus/rules/recording_rules.yml"),
                root.resolve("deployment/observability/prometheus/alert_rules.yml"),
                root.resolve("deployment/observability/prometheus/recording_rules.yml")
        )) {
            Object parsed = yaml.load(Files.readString(ruleFile));
            assertThat(parsed).as("YAML rule file %s must parse", ruleFile).isNotNull();
        }
    }

    @Test
    void hostInventoryHasNoStaticQuotaPlaceholdersOrDuplicateSuiteMetrics() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        if (!Files.exists(root.resolve("deployment/observability"))) {
            root = root.getParent();
        }
        String script = Files.readString(root.resolve("deployment/observability/inventory/publish-host-inventory.sh"));
        assertThat(script).doesNotContain("openautomate_quota_starvation_total");
        assertThat(script).doesNotContain("openautomate_quota_reconciliation_drift_total");
        assertThat(script).doesNotContain("openautomate_suite_executions_total");
        assertThat(script).doesNotContain("openautomate_executions_total");
        assertThat(script).doesNotContain("openautomate_suite_schedules_total_count");
    }
}
