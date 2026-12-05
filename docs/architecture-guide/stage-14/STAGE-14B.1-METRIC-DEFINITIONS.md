# Stage 14B.1 — Metric Definitions

To prevent misleading aggregations across heterogeneous test harnesses, Stage 14 enforces the following distinct metric definitions:

| Metric | Unit / Scope | Never Combine With |
| :--- | :--- | :--- |
| **Test source files** | Count of files on disk in test directories (`231` backend, `49` execution-core, `16` worker, `79` audited frontend, `11` extension, `6` ops/load) | Executed test counts |
| **Test classes** | Actual executable test classes (excludes `2` harness classes and `2` 0-byte empty placeholders in backend) | Support classes or placeholders |
| **Test-support classes** | Reusable harnesses (`ClusterTestHarness.java`, `ClusterTestNode.java`) | Executable test classes |
| **Empty placeholders** | 0-byte files on disk (`ConcurrentDatasetSnapshotConsistencyTest.java`, `EndToEndSensitivityAndTraceSuppressionIntegrationTest.java`) | Executable test classes |
| **Test annotations** | Static `@Test`, `@ParameterizedTest`, `@RepeatedTest` annotations in Java (`1,581` backend, `512` execution-core, `83` worker) | Vitest calls or executed pass counts |
| **Test calls** | Static `it(` / `test(` declarations in TypeScript (`602` audited frontend baseline, `204` extension) | Runtime-expanded `it.each`/loop counts |
| **Python test methods** | Static `def test_*` methods in Python `unittest` (`71` across 2 deployment files) | JUnit annotations or k6 scripts |
| **Load scripts** | Standalone `k6` performance scripts (`4` scenarios + `2` shared helpers) | Unit/integration test counts |
| **Discovered tests** | Tests selected by a configured runner (e.g., Surefire vs Failsafe; excludes `10` `execution-core` `*IntegrationTest.java`) | Total files on disk |
| **Executed tests** | Tests actually run by a recorded command (e.g., `vitest run`: `615` pre-Stage-14B / `634` with Stage 14B) | Static source counts |
