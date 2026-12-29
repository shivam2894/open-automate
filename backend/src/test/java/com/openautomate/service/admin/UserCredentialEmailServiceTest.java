package com.openautomate.service.admin;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserCredentialEmailServiceTest {

    @Test
    void sendWelcomeCredentialsSendsEscapedHtmlEmailAndReturnsTrue() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        UserCredentialEmailService service = new UserCredentialEmailService(
                mailSender, "smtp.example.com", "noreply@openautomate.local", "http://localhost:5173/");

        boolean sent = service.sendWelcomeCredentials("alice@example.com", "Alice <Admin>", "TmpPass@123!");

        assertTrue(sent);
        verify(mailSender, times(1)).send(mimeMessage);
        assertEquals("[OpenAutomate] Your Account Credentials", mimeMessage.getSubject());
        String body = (String) mimeMessage.getContent();
        assertTrue(body.contains("alice@example.com"));
        assertTrue(body.contains("TmpPass@123!"));
        assertTrue(body.contains("Alice &lt;Admin&gt;"));
        assertFalse(body.contains("Alice <Admin>"));
        assertTrue(body.contains("http://localhost:5173/login"));
    }

    @Test
    void sendWelcomeCredentialsReturnsFalseWhenSmtpUnconfigured() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        UserCredentialEmailService service = new UserCredentialEmailService(
                mailSender, "", "noreply@openautomate.local", "http://localhost:5173");

        boolean sent = service.sendWelcomeCredentials("alice@example.com", "Alice", "TmpPass@123!");

        assertFalse(sent);
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void sendPasswordResetCredentialsSendsResetSubjectAndBody() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        UserCredentialEmailService service = new UserCredentialEmailService(
                mailSender, "smtp.example.com", "noreply@openautomate.local", "http://localhost:5173");

        UserCredentialEmailService.EmailDeliveryResult result =
                service.sendPasswordResetCredentialsWithStatus("bob@example.com", "Bob", "ResetPass@999!");

        assertTrue(result.sent());
        assertNull(result.errorReason());
        verify(mailSender, times(1)).send(mimeMessage);
        assertEquals("[OpenAutomate] Your Password Has Been Reset", mimeMessage.getSubject());
        String body = (String) mimeMessage.getContent();
        assertTrue(body.contains("bob@example.com"));
        assertTrue(body.contains("ResetPass@999!"));
        assertTrue(body.contains("reset your OpenAutomate password"));
    }
}
