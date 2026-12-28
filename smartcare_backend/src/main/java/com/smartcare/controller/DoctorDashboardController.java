package com.smartcare.controller;

import com.smartcare.model.Appointment;
import com.smartcare.model.MedicalRecord;
import com.smartcare.security.JwtTokenProvider;
import com.smartcare.service.DoctorDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/doctor/dashboard")
@RequiredArgsConstructor
public class DoctorDashboardController {

    private final DoctorDashboardService doctorDashboardService;
    private final JwtTokenProvider jwtTokenProvider;

    // ── JWT Helper ───────────────────────────────────────────────────────────

    private String extractDoctorId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                return jwtTokenProvider.getClaimsFromToken(authHeader.substring(7)).get("doctorId", String.class);
            } catch (Exception ignored) {}
        }
        return null;
    }

    // ── Doctor Statistics ─────────────────────────────────────────────────────

    @GetMapping("/stats")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<?> getDoctorStats(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String doctorId = extractDoctorId(authHeader);
            if (doctorId == null) {
                return ResponseEntity.status(401).body("Doctor ID not found in token");
            }
            
            DoctorDashboardService.DoctorStats stats = doctorDashboardService.getDoctorStats(doctorId);
            return ResponseEntity.ok(stats);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Consultation History ─────────────────────────────────────────────────

    @GetMapping("/consultation-history")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<?> getConsultationHistory(
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "scheduledDate") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String doctorId = extractDoctorId(authHeader);
            if (doctorId == null) {
                return ResponseEntity.status(401).body("Doctor ID not found in token");
            }
            
            Sort.Direction sortDirection = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
            Pageable pageable = PageRequest.of(page, size, Sort.by(sortDirection, sortBy));
            
            Page<Appointment> history = doctorDashboardService.getConsultationHistory(
                    doctorId, dateFrom, dateTo, status, pageable);
            
            return ResponseEntity.ok(history);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Calendar View ───────────────────────────────────────────────────────

    @GetMapping("/calendar")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<?> getAppointmentsByDateRange(
            @RequestParam String dateFrom,
            @RequestParam String dateTo,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String doctorId = extractDoctorId(authHeader);
            if (doctorId == null) {
                return ResponseEntity.status(401).body("Doctor ID not found in token");
            }
            
            Map<String, List<Appointment>> appointments = doctorDashboardService.getAppointmentsByDateRange(
                    doctorId, dateFrom, dateTo);
            
            return ResponseEntity.ok(appointments);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── No-Show Tracking ─────────────────────────────────────────────────────

    @GetMapping("/no-shows")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<?> getNoShowRecords(
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String doctorId = extractDoctorId(authHeader);
            if (doctorId == null) {
                return ResponseEntity.status(401).body("Doctor ID not found in token");
            }
            
            List<DoctorDashboardService.NoShowRecord> noShows = doctorDashboardService.getNoShowRecords(
                    doctorId, dateFrom, dateTo);
            
            return ResponseEntity.ok(noShows);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Patient Medical Records ───────────────────────────────────────────────

    @GetMapping("/patient/{patientId}/medical-records")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<?> getPatientMedicalRecords(
            @PathVariable String patientId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String doctorId = extractDoctorId(authHeader);
            if (doctorId == null) {
                return ResponseEntity.status(401).body("Doctor ID not found in token");
            }
            
            List<MedicalRecord> records = doctorDashboardService.getPatientMedicalRecordsForDoctor(
                    doctorId, patientId);
            
            return ResponseEntity.ok(records);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Today's Schedule ─────────────────────────────────────────────────────

    @GetMapping("/today-schedule")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<?> getTodaySchedule(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String doctorId = extractDoctorId(authHeader);
            if (doctorId == null) {
                return ResponseEntity.status(401).body("Doctor ID not found in token");
            }
            
            List<Appointment> schedule = doctorDashboardService.getTodaySchedule(doctorId);
            
            return ResponseEntity.ok(schedule);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}
