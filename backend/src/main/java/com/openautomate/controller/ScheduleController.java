package com.openautomate.controller;

import com.openautomate.dto.schedule.CreateScheduleRequest;
import com.openautomate.dto.schedule.ScheduleResponse;
import com.openautomate.dto.schedule.UpdateScheduleRequest;
import com.openautomate.service.schedule.SuiteScheduleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/schedules")
public class ScheduleController {

    private final SuiteScheduleService suiteScheduleService;

    public ScheduleController(SuiteScheduleService suiteScheduleService) {
        this.suiteScheduleService = suiteScheduleService;
    }

    @GetMapping
    public ResponseEntity<List<ScheduleResponse>> listSchedules(
            @PathVariable("projectId") String projectId,
            @RequestParam(name = "suiteId", required = false) String suiteId) {
        if (suiteId != null && !suiteId.isBlank()) {
            return ResponseEntity.ok(suiteScheduleService.getSchedulesForSuite(projectId, suiteId.trim()));
        }
        return ResponseEntity.ok(suiteScheduleService.getSchedules(projectId));
    }

    @GetMapping("/{scheduleId}")
    public ResponseEntity<ScheduleResponse> getSchedule(
            @PathVariable("projectId") String projectId,
            @PathVariable("scheduleId") String scheduleId) {
        return ResponseEntity.ok(suiteScheduleService.getSchedule(projectId, scheduleId));
    }

    @PostMapping
    public ResponseEntity<ScheduleResponse> createSchedule(
            @PathVariable("projectId") String projectId,
            @Valid @RequestBody CreateScheduleRequest request) {
        ScheduleResponse created = suiteScheduleService.createSchedule(projectId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{scheduleId}")
    public ResponseEntity<ScheduleResponse> updateSchedule(
            @PathVariable("projectId") String projectId,
            @PathVariable("scheduleId") String scheduleId,
            @Valid @RequestBody UpdateScheduleRequest request) {
        return ResponseEntity.ok(suiteScheduleService.updateSchedule(projectId, scheduleId, request));
    }

    @PatchMapping("/{scheduleId}/toggle")
    public ResponseEntity<ScheduleResponse> toggleSchedule(
            @PathVariable("projectId") String projectId,
            @PathVariable("scheduleId") String scheduleId,
            @RequestParam("enabled") boolean enabled) {
        return ResponseEntity.ok(suiteScheduleService.toggleSchedule(projectId, scheduleId, enabled));
    }

    @DeleteMapping("/{scheduleId}")
    public ResponseEntity<Void> deleteSchedule(
            @PathVariable("projectId") String projectId,
            @PathVariable("scheduleId") String scheduleId) {
        suiteScheduleService.deleteSchedule(projectId, scheduleId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{scheduleId}/trigger")
    public ResponseEntity<ScheduleResponse> triggerScheduleNow(
            @PathVariable("projectId") String projectId,
            @PathVariable("scheduleId") String scheduleId) {
        ScheduleResponse schedule = suiteScheduleService.getSchedule(projectId, scheduleId);
        Instant triggerInstant = Instant.now();
        suiteScheduleService.processDueOccurrence(scheduleId, triggerInstant);
        return ResponseEntity.ok(suiteScheduleService.getSchedule(projectId, scheduleId));
    }
}
