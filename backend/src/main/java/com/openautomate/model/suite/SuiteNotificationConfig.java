package com.openautomate.model.suite;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Email notification settings persisted inside a TestSuite YAML definition.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SuiteNotificationConfig {

    private boolean emailEnabled = false;
    private List<String> recipientEmails = new ArrayList<>();
    private NotificationTrigger notifyOn = NotificationTrigger.ALWAYS;

    public SuiteNotificationConfig() {
    }

    public SuiteNotificationConfig(boolean emailEnabled, List<String> recipientEmails, NotificationTrigger notifyOn) {
        this.emailEnabled = emailEnabled;
        this.recipientEmails = recipientEmails != null ? new ArrayList<>(recipientEmails) : new ArrayList<>();
        this.notifyOn = notifyOn != null ? notifyOn : NotificationTrigger.ALWAYS;
    }

    public boolean isEmailEnabled() {
        return emailEnabled;
    }

    public void setEmailEnabled(boolean emailEnabled) {
        this.emailEnabled = emailEnabled;
    }

    public List<String> getRecipientEmails() {
        return recipientEmails;
    }

    public void setRecipientEmails(List<String> recipientEmails) {
        this.recipientEmails = recipientEmails != null ? new ArrayList<>(recipientEmails) : new ArrayList<>();
    }

    public NotificationTrigger getNotifyOn() {
        return notifyOn != null ? notifyOn : NotificationTrigger.ALWAYS;
    }

    public void setNotifyOn(NotificationTrigger notifyOn) {
        this.notifyOn = notifyOn != null ? notifyOn : NotificationTrigger.ALWAYS;
    }

    public SuiteNotificationConfig copy() {
        return new SuiteNotificationConfig(emailEnabled, recipientEmails, notifyOn);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SuiteNotificationConfig that)) return false;
        return emailEnabled == that.emailEnabled
                && Objects.equals(recipientEmails, that.recipientEmails)
                && getNotifyOn() == that.getNotifyOn();
    }

    @Override
    public int hashCode() {
        return Objects.hash(emailEnabled, recipientEmails, getNotifyOn());
    }
}
