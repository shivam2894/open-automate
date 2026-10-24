package com.openautomate.exception;

public class ScheduleNotFoundException extends RuntimeException {

    public ScheduleNotFoundException(String message) {
        super(message);
    }

    public ScheduleNotFoundException(String projectId, String scheduleId) {
        super(String.format("Schedule '%s' was not found in project '%s'", scheduleId, projectId));
    }
}
