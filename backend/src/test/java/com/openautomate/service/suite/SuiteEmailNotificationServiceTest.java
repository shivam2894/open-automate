package com.openautomate.service.suite;

import com.openautomate.model.suite.NotificationTrigger;
import com.openautomate.model.suite.SuiteExecutionResult;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.SuiteNotificationConfig;
import com.openautomate.model.suite.TestCaseExecutionSummary;
import com.openautomate.model.suite.TestCaseExecutionSummaryStatus;
import com.openautomate.model.suite.TestSuite;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SuiteEmailNotificationServiceTest {

    @Test
    void shouldNotifyRespectsEnabledRecipientsAndTrigger() {
        SuiteEmailNotificationService service = new SuiteEmailNotificationService(null, "", "noreply@test.local", "http://localhost:5173");

        TestSuite suite = new TestSuite();
        suite.setName("Smoke Suite");
        SuiteExecutionResult passedResult = new SuiteExecutionResult();
        passedResult.setStatus(SuiteExecutionStatus.PASSED);

        assertFalse(service.shouldNotify(suite, passedResult));

        suite.setNotifications(new SuiteNotificationConfig(true, List.of(), NotificationTrigger.ALWAYS));
        assertFalse(service.shouldNotify(suite, passedResult));

        suite.setNotifications(new SuiteNotificationConfig(true, List.of("qa@example.com"), NotificationTrigger.ON_FAILURE));
        assertFalse(service.shouldNotify(suite, passedResult));

        SuiteExecutionResult failedResult = new SuiteExecutionResult();
        failedResult.setStatus(SuiteExecutionStatus.FAILED);
        assertTrue(service.shouldNotify(suite, failedResult));

        suite.setNotifications(new SuiteNotificationConfig(true, List.of("qa@example.com"), NotificationTrigger.ALWAYS));
        assertTrue(service.shouldNotify(suite, passedResult));
    }

    @Test
    void sendSuiteReportEmailInvokesJavaMailSenderWithEscapedHtml() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        SuiteEmailNotificationService service = new SuiteEmailNotificationService(
                mailSender, "smtp.example.com", "noreply@openautomate.local", "http://localhost:5173/");

        TestSuite suite = new TestSuite();
        suite.setId("suite-1");
        suite.setName("Nightly <Regression>");
        suite.setNotifications(new SuiteNotificationConfig(true, List.of("qa@example.com"), NotificationTrigger.ALWAYS));

        TestCaseExecutionSummary tc = new TestCaseExecutionSummary();
        tc.setTestCaseId("tc-1");
        tc.setTestCaseName("Login <script>alert(1)</script>");
        tc.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        tc.setDurationMs(1500);

        SuiteExecutionResult result = new SuiteExecutionResult();
        result.setSuiteExecutionId("exec-123");
        result.setProjectId("proj-1");
        result.setStatus(SuiteExecutionStatus.PASSED);
        result.setPassedCount(1);
        result.setTotalTestCases(1);
        result.setDurationMs(1500);
        result.setTestCaseResults(List.of(tc));

        service.sendSuiteReportEmail(suite, result, "Demo Project", List.of("qa@example.com"));

        verify(mailSender, times(1)).send(mimeMessage);
        assertEquals("[OpenAutomate] Suite \"Nightly <Regression>\" PASSED (1/1 passed)", mimeMessage.getSubject());
        String body = (String) mimeMessage.getContent();
        assertTrue(body.contains("Demo Project"));
        assertTrue(body.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertFalse(body.contains("<script>alert(1)</script>"));
    }

    @Test
    void sendSuiteReportEmailSkipsGracefullyWhenSmtpHostMissing() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SuiteEmailNotificationService service = new SuiteEmailNotificationService(
                mailSender, "", "noreply@openautomate.local", "http://localhost:5173");

        TestSuite suite = new TestSuite();
        suite.setName("Smoke");
        SuiteExecutionResult result = new SuiteExecutionResult();
        result.setStatus(SuiteExecutionStatus.PASSED);

        assertDoesNotThrow(() -> service.sendSuiteReportEmail(suite, result, "Demo", List.of("qa@example.com")));
        verify(mailSender, never()).send(any(MimeMessage.class));
    }
}
