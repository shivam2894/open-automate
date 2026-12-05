# Stage 14B — Catalog Inventory

## 1. Surface Inventory (`TESTING_SURFACES`: 6 Surfaces)

| Surface ID | Directory | Total Files | Primary Categories (Mutually Exclusive Sum) | Case Metric | Runners |
| :--- | :--- | ---: | :--- | :--- | :--- |
| `backend` | `backend/src/test/java` | 231 | `112` `@SpringBootTest` + `48` Mockito + `44` plain JUnit + `16` `@WebMvcTest` + `7` `MultiNode*` + `2` harness + `2` empty placeholders = **231** | `1581` `junit-test-annotations` | `maven-surefire`, `maven-failsafe` |
| `execution-core` | `execution-core/src/test/java` | 49 | `35` Playwright browser + `14` non-Playwright unit = **49** | `512` `junit-test-annotations` | `maven-surefire`, `not-wired-in-pom` |
| `worker` | `worker/src/test/java` | 16 | `16` plain JUnit / embedded HTTP = **16** | `83` `junit-test-annotations` | `maven-surefire` |
| `frontend` | `frontend/src` | 79 | `79` Vitest `jsdom` suites = **79** | `602` `vitest-test-calls` | `vitest-jsdom` |
| `extension` | `extension/src/test` | 11 | `11` Vitest `node` suites = **11** | `204` `vitest-test-calls` | `vitest-node` |
| `ops-and-load` | `scripts/deployment & load-tests` | 6 | `2` Python `unittest` + `4` `k6` scripts = **6** | `71` `python-unittest-methods` | `python-unittest`, `k6-cli` |

---

## 2. Catalog Counts Summary

- `TESTING_SURFACES`: **6**
- `TEST_SUITES_CATALOG`: **24** representative/critical suites across all 6 surfaces
- `TEST_INFRASTRUCTURE_CATALOG`: **9** infrastructure components
- `CI_QUALITY_GATE_STAGES`: **11** `Jenkinsfile` stages (Stages 1–11)
- `CI_QUALITY_GAP_FINDINGS`: **8** findings (`F14A-01` through `F14A-08`)
- `TEST_TRACEABILITY_CATALOG`: **15** domains (`8` `verified`, `5` `partially-verified`, `2` `not-found-in-current-repository`)
- `TESTING_PLAYBOOKS`: **12** playbooks
- Stage 14 verified `SourceReference` line ranges: **99**
