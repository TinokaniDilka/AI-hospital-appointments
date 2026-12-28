package com.smartcare.controller;

import com.smartcare.model.*;
import com.smartcare.security.JwtTokenProvider;
import com.smartcare.service.PatientDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/patient/dashboard")
@RequiredArgsConstructor
public class PatientDashboardController {

    private final PatientDashboardService patientDashboardService;
    private final JwtTokenProvider jwtTokenProvider;

    // ── JWT Helper ───────────────────────────────────────────────────────────

    private String extractPatientId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                return jwtTokenProvider.getClaimsFromToken(authHeader.substring(7)).get("patientId", String.class);
            } catch (Exception ignored) {}
        }
        return null;
    }

    // ── Patient Statistics ────────────────────────────────────────────────────

    @GetMapping("/stats")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> getPatientStats(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String patientId = extractPatientId(authHeader);
            if (patientId == null) {
                return ResponseEntity.status(401).body("Patient ID not found in token");
            }
            
            PatientDashboardService.PatientStats stats = patientDashboardService.getPatientStats(patientId);
            return ResponseEntity.ok(stats);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Medical History ───────────────────────────────────────────────────────

    @GetMapping("/medical-history")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> getMedicalHistory(
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String patientId = extractPatientId(authHeader);
            if (patientId == null) {
                return ResponseEntity.status(401).body("Patient ID not found in token");
            }
            
            List<MedicalRecord> history;
            if (dateFrom != null && dateTo != null) {
                history = patientDashboardService.getMedicalHistoryByDateRange(patientId, dateFrom, dateTo);
            } else {
                history = patientDashboardService.getMedicalHistory(patientId);
            }
            
            return ResponseEntity.ok(history);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Appointments with Filters ─────────────────────────────────────────────

    @GetMapping("/appointments")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> getAppointments(
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "scheduledDate") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String patientId = extractPatientId(authHeader);
            if (patientId == null) {
                return ResponseEntity.status(401).body("Patient ID not found in token");
            }
            
            Sort.Direction sortDirection = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
            Pageable pageable = PageRequest.of(page, size, Sort.by(sortDirection, sortBy));
            
            Page<Appointment> appointments = patientDashboardService.getAppointmentsWithFilters(
                    patientId, dateFrom, dateTo, status, pageable);
            
            return ResponseEntity.ok(appointments);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Upcoming Appointments ─────────────────────────────────────────────────

    @GetMapping("/upcoming-appointments")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> getUpcomingAppointments(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String patientId = extractPatientId(authHeader);
            if (patientId == null) {
                return ResponseEntity.status(401).body("Patient ID not found in token");
            }
            
            List<Appointment> appointments = patientDashboardService.getUpcomingAppointments(patientId);
            return ResponseEntity.ok(appointments);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Prescriptions ───────────────────────────────────────────────────────

    @GetMapping("/prescriptions")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> getPrescriptions(
            @RequestParam(defaultValue = "false") boolean activeOnly,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String patientId = extractPatientId(authHeader);
            if (patientId == null) {
                return ResponseEntity.status(401).body("Patient ID not found in token");
            }
            
            List<Prescription> prescriptions;
            if (activeOnly) {
                prescriptions = patientDashboardService.getActivePrescriptions(patientId);
            } else {
                prescriptions = patientDashboardService.getPrescriptions(patientId);
            }
            
            return ResponseEntity.ok(prescriptions);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Allergies ────────────────────────────────────────────────────────────

    @GetMapping("/allergies")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> getAllergies(
            @RequestParam(defaultValue = "false") boolean activeOnly,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String patientId = extractPatientId(authHeader);
            if (patientId == null) {
                return ResponseEntity.status(401).body("Patient ID not found in token");
            }
            
            List<Allergy> allergies;
            if (activeOnly) {
                allergies = patientDashboardService.getActiveAllergies(patientId);
            } else {
                allergies = patientDashboardService.getAllergies(patientId);
            }
            
            return ResponseEntity.ok(allergies);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Payment History / Receipts ────────────────────────────────────────────

    @GetMapping("/payments")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> getPaymentHistory(
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String patientId = extractPatientId(authHeader);
            if (patientId == null) {
                return ResponseEntity.status(401).body("Patient ID not found in token");
            }
            
            Sort.Direction sortDirection = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
            Pageable pageable = PageRequest.of(page, size, Sort.by(sortDirection, sortBy));
            
            Page<Payment> payments = patientDashboardService.getPaymentHistoryWithFilters(
                    patientId, dateFrom, dateTo, status, pageable);
            
            return ResponseEntity.ok(payments);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Lab Tests ────────────────────────────────────────────────────────────

    @GetMapping("/lab-tests")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> getLabTests(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String patientId = extractPatientId(authHeader);
            if (patientId == null) {
                return ResponseEntity.status(401).body("Patient ID not found in token");
            }
            
            List<LabTest> labTests = patientDashboardService.getLabTests(patientId);
            return ResponseEntity.ok(labTests);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Search Doctors ───────────────────────────────────────────────────────

    @GetMapping("/search-doctors")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<?> searchDoctors(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String specialization,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String hospitalId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "doctorName") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {
        try {
            Sort.Direction sortDirection = "desc".equalsIgnoreCase(sortDir) ? Sort.Direction.DESC : Sort.Direction.ASC;
            Pageable pageable = PageRequest.of(page, size, Sort.by(sortDirection, sortBy));
            
            Page<Doctor> doctors = patientDashboardService.searchDoctors(
                    name, specialization, department, hospitalId, pageable);
            
            return ResponseEntity.ok(doctors);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}
