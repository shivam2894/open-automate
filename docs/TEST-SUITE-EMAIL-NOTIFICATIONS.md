# Test Suite Email Notifications

Automatically send an HTML execution summary email to configured user email addresses whenever a Test Suite finishes executing (manual run, parallel run, or scheduled run).

---

## 1. Overview & Capabilities

- **Per-Suite Configuration**: Persisted inside each suite's YAML definition (`<projectPath>/suites/<suiteId>.yaml`) under `notifications`:
  - `emailEnabled` (`boolean`): Enable or disable email notifications for the suite.
  - `notifyOn` (`ALWAYS` | `ON_FAILURE`):
    - `ALWAYS`: Send email on `PASSED`, `FAILED`, `ERROR`, or `CANCELLED`.
    - `ON_FAILURE`: Send email only when suite status is `FAILED` or `ERROR`.
  - `recipientEmails` (`string[]`): Up to 20 validated, deduplicated recipient email addresses.
- **Non-Blocking Async Dispatch**: Emails are sent asynchronously on a Java virtual thread (`SuiteEmailNotificationService`) after the suite report is persisted, so mail server latency or errors never block or fail test execution.
- **OWASP-Safe HTML Report**: Escapes project names, suite names, test case names, and failure summaries (`HtmlUtils.htmlEscape`) and includes status badge, pass/fail/not-run counts, duration, per-test-case breakdown, and a direct link to the project's Test Suites tab.
- **Graceful Local Fallback**: If `spring.mail.host` is not configured (empty), the backend logs a `WARN` message and skips sending without throwing errors.

---

## 2. Files Added & Modified

### Backend (`backend/`)
- `backend/pom.xml`: Added `spring-boot-starter-mail`.
- `backend/src/main/resources/application.properties`: Added `spring.mail.*` and `openautomate.notifications.*` configuration properties.
- `backend/src/main/java/com/openautomate/model/suite/NotificationTrigger.java`: `ALWAYS` / `ON_FAILURE` enum.
- `backend/src/main/java/com/openautomate/model/suite/SuiteNotificationConfig.java`: Suite notification configuration model.
- `backend/src/main/java/com/openautomate/model/suite/TestSuite.java`: Added `notifications` field.
- `backend/src/main/java/com/openautomate/dto/suite/CreateTestSuiteRequest.java`, `UpdateTestSuiteRequest.java`, `TestSuiteResponse.java`: Exposed `notifications` in suite API contracts.
- `backend/src/main/java/com/openautomate/service/suite/TestSuiteService.java`: Email syntax validation, normalization, deduplication, max-20 limit, and duplication support.
- `backend/src/main/java/com/openautomate/service/suite/SuiteEmailNotificationService.java`: Async HTML email builder and `JavaMailSender` dispatcher.
- `backend/src/main/java/com/openautomate/service/suite/SuiteExecutionService.java`: Calls `dispatchCompletionNotification(...)` on sequential, parallel, and error completion paths.
- `backend/src/test/java/com/openautomate/service/suite/SuiteEmailNotificationServiceTest.java`: Unit tests for trigger rules, HTML escaping, `JavaMailSender` invocation, and missing-SMTP fallback.

### Frontend (`frontend/`)
- `frontend/src/types/index.ts`: Added `NotificationTrigger`, `SuiteNotificationConfig`, and `notifications` on `TestSuite`, `CreateTestSuitePayload`, and `UpdateTestSuitePayload`.
- `frontend/src/components/suites/TestSuiteEditorModal.tsx`: Added the **Email Notifications** section (enable toggle, `Notify When` selector, and recipient email chip input with validation).
- `frontend/src/components/suites/TestSuiteListSection.tsx`: Added recipient email count badge on suite cards when notifications are enabled.

---

## 3. Configuration (SMTP Environment Variables)

Configure SMTP via environment variables before starting the backend (`backend/src/main/resources/application.properties`):

| Variable | Default | Description |
| :--- | :--- | :--- |
| `SPRING_MAIL_HOST` | *(empty)* | SMTP server host (e.g. `smtp.gmail.com`, `sandbox.smtp.mailtrap.io`) |
| `SPRING_MAIL_PORT` | `587` | SMTP server port |
| `SPRING_MAIL_USERNAME` | *(empty)* | SMTP username |
| `SPRING_MAIL_PASSWORD` | *(empty)* | SMTP password or App Password |
| `SPRING_MAIL_SMTP_AUTH` | `true` | Enable SMTP authentication |
| `SPRING_MAIL_STARTTLS_ENABLED` | `true` | Enable STARTTLS |
| `OPENAUTOMATE_EMAIL_FROM` | `noreply@openautomate.local` | Sender `From` address |
| `OPENAUTOMATE_APP_BASE_URL` | `http://localhost:5173` | Base URL used for the "Open in OpenAutomate" link in emails |

### Example (Gmail with App Password)
```bash
export SPRING_MAIL_HOST=smtp.gmail.com
export SPRING_MAIL_PORT=587
export SPRING_MAIL_USERNAME=your-email@gmail.com
export SPRING_MAIL_PASSWORD=your-16-char-app-password
export OPENAUTOMATE_EMAIL_FROM=your-email@gmail.com
export OPENAUTOMATE_APP_BASE_URL=http://localhost:5173
```

---

## 4. Steps to Use in the UI

1. Start the **Backend** (with the SMTP environment variables above) and **Frontend** (`http://localhost:5173`).
2. Open a project and navigate to the **Test Suites** tab.
3. Click **New Test Suite** (or **Edit** on an existing suite).
4. Scroll to the **Email Notifications** section:
   - Check **Enabled**.
   - Select **Notify When**: `Always (Pass, Fail, or Error)` or `Only on Failure / Error`.
   - Enter a user's email address in **Recipient Emails** and press `Enter`, `,`, or click **Add** (repeat for multiple recipients).
5. Click **Save Suite**.
6. Run the suite manually (**Run Suite**) or via **Schedules** — when the suite finishes, an HTML summary email is automatically sent to all configured recipients.

---

## 5. Verification & Running Tests

### Backend Unit Tests
If you previously ran `mvn spring-boot:run` as `root`, ensure your user owns `target/` directories first:
```bash
sudo chown -R $(whoami):$(whoami) backend/target execution-core/target
```
Then run the notification and suite service unit tests:
```bash
mvn test -pl backend -am -Dtest=SuiteEmailNotificationServiceTest,TestSuiteServiceTest -Dsurefire.failIfNoSpecifiedTests=false
```

### Frontend Unit Tests
```bash
cd frontend
npx vitest run src/test/TestSuite.test.tsx --no-cache
```
