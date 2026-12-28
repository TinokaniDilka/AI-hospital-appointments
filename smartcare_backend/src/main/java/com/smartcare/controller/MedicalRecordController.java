package com.smartcare.controller;

import com.smartcare.model.*;
import com.smartcare.security.JwtTokenProvider;
import com.smartcare.service.AuditLogService;
import com.smartcare.service.MedicalRecordService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

@RestController
@RequestMapping("/api/v1/medical-records")
@RequiredArgsConstructor
public class MedicalRecordController {

    private final MedicalRecordService medicalRecordService;
    private final JwtTokenProvider jwtTokenProvider;

    // ── Request DTOs ─────────────────────────────────────────────────────────

    @Data
    public static class MedicalRecordRequest {
        @NotBlank(message = "Patient ID is required")
        private String patientId;
        @NotBlank(message = "Patient name is required")
        private String patientName;
        @NotBlank(message = "Doctor ID is required")
        private String doctorId;
        @NotBlank(message = "Doctor name is required")
        private String doctorName;
        private String appointmentId;
        private String hospitalId;
        private String hospitalName;
        private String branchId;
        private String branchName;
        private String departmentId;
        private String departmentName;
        private String visitDate;
        private String visitType;
        private String chiefComplaint;
        private String presentIllnessHistory;
        private String pastMedicalHistory;
        private String familyHistory;
        private String socialHistory;
        private MedicalRecord.VitalSigns vitalSigns;
        private String examinationFindings;
        private String systemicExamination;
        private List<MedicalRecord.Diagnosis> diagnoses;
        private String primaryDiagnosis;
        private String secondaryDiagnosis;
        private String treatmentPlan;
        private String followUpInstructions;
        private String followUpDate;
        private List<String> documentUrls;
    }

    @Data
    public static class PrescriptionRequest {
        @NotBlank(message = "Patient ID is required")
        private String patientId;
        @NotBlank(message = "Patient name is required")
        private String patientName;
        @NotBlank(message = "Doctor ID is required")
        private String doctorId;
        @NotBlank(message = "Doctor name is required")
        private String doctorName;
        private String appointmentId;
        private String medicalRecordId;
        private String hospitalId;
        private String hospitalName;
        private String prescriptionDate;
        private List<Prescription.Medication> medications;
        private String generalInstructions;
        private String warningNotes;
    }

    @Data
    public static class AllergyRequest {
        @NotBlank(message = "Patient ID is required")
        private String patientId;
        @NotBlank(message = "Patient name is required")
        private String patientName;
        @NotBlank(message = "Allergen is required")
        private String allergen;
        private String allergenType;
        private String severity;
        private String reaction;
        private String reactionDescription;
        private String onsetDate;
        private String reportedBy;
        private String notes;
        private String emergencyInstructions;
    }

    @Data
    public static class LabTestRequest {
        @NotBlank(message = "Patient ID is required")
        private String patientId;
        @NotBlank(message = "Patient name is required")
        private String patientName;
        @NotBlank(message = "Doctor ID is required")
        private String doctorId;
        @NotBlank(message = "Doctor name is required")
        private String doctorName;
        private String appointmentId;
        private String medicalRecordId;
        private String hospitalId;
        private String hospitalName;
        @NotBlank(message = "Test name is required")
        private String testName;
        private String testCategory;
        private String testCode;
        private String clinicalIndication;
        private String priority;
        private String sampleType;
    }

    @Data
    public static class LabTestResultRequest {
        private java.util.Map<String, LabTest.TestResult> results;
        private String interpretation;
        private String abnormalFlags;
        private String reportUrl;
        private String notes;
        private String technicianNotes;
    }

    // ── JWT Helper ───────────────────────────────────────────────────────────

    private String extractUserId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                return jwtTokenProvider.getClaimsFromToken(authHeader.substring(7)).getSubject();
            } catch (Exception ignored) {}
        }
        return null;
    }

    private String extractRole(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                return jwtTokenProvider.getClaimsFromToken(authHeader.substring(7)).get("role", String.class);
            } catch (Exception ignored) {}
        }
        return null;
    }

    // ── Medical Records ────────────────────────────────────────────────────────

    @PostMapping
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> createMedicalRecord(
            @Valid @RequestBody MedicalRecordRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            
            MedicalRecord record = MedicalRecord.builder()
                    .patientId(req.getPatientId())
                    .patientName(req.getPatientName())
                    .doctorId(req.getDoctorId())
                    .doctorName(req.getDoctorName())
                    .appointmentId(req.getAppointmentId())
                    .hospitalId(req.getHospitalId())
                    .hospitalName(req.getHospitalName())
                    .branchId(req.getBranchId())
                    .branchName(req.getBranchName())
                    .departmentId(req.getDepartmentId())
                    .departmentName(req.getDepartmentName())
                    .visitDate(req.getVisitDate() != null ? req.getVisitDate() : java.time.LocalDate.now().toString())
                    .visitTimestamp(java.time.Instant.now())
                    .visitType(req.getVisitType() != null ? req.getVisitType() : "ROUTINE")
                    .chiefComplaint(req.getChiefComplaint())
                    .presentIllnessHistory(req.getPresentIllnessHistory())
                    .pastMedicalHistory(req.getPastMedicalHistory())
                    .familyHistory(req.getFamilyHistory())
                    .socialHistory(req.getSocialHistory())
                    .vitalSigns(req.getVitalSigns())
                    .examinationFindings(req.getExaminationFindings())
                    .systemicExamination(req.getSystemicExamination())
                    .diagnoses(req.getDiagnoses())
                    .primaryDiagnosis(req.getPrimaryDiagnosis())
                    .secondaryDiagnosis(req.getSecondaryDiagnosis())
                    .treatmentPlan(req.getTreatmentPlan())
                    .followUpInstructions(req.getFollowUpInstructions())
                    .followUpDate(req.getFollowUpDate())
                    .documentUrls(req.getDocumentUrls())
                    .build();
            
            MedicalRecord saved = medicalRecordService.createMedicalRecord(record, userId);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN', 'PATIENT')")
    public ResponseEntity<?> getMedicalRecord(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            MedicalRecord record = medicalRecordService.getMedicalRecordById(id);
            
            // Patients can only view their own records
            String role = extractRole(authHeader);
            if ("ROLE_PATIENT".equals(role)) {
                String tokenPatientId = extractPatientId(authHeader);
                if (tokenPatientId == null || !tokenPatientId.equals(record.getPatientId())) {
                    return ResponseEntity.status(403).body("Access denied: You can only view your own medical records");
                }
            }
            
            return ResponseEntity.ok(record);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/patient/{patientId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN', 'PATIENT')")
    public ResponseEntity<?> getPatientMedicalHistory(
            @PathVariable String patientId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            // Patients can only view their own history
            String role = extractRole(authHeader);
            if ("ROLE_PATIENT".equals(role)) {
                String tokenPatientId = extractPatientId(authHeader);
                if (tokenPatientId == null || !tokenPatientId.equals(patientId)) {
                    return ResponseEntity.status(403).body("Access denied: You can only view your own medical records");
                }
            }
            
            List<MedicalRecord> records = medicalRecordService.getPatientMedicalHistory(patientId);
            return ResponseEntity.ok(records);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/doctor/{doctorId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> getDoctorMedicalRecords(@PathVariable String doctorId) {
        try {
            List<MedicalRecord> records = medicalRecordService.getDoctorMedicalRecords(doctorId);
            return ResponseEntity.ok(records);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/appointment/{appointmentId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> getAppointmentMedicalRecords(@PathVariable String appointmentId) {
        try {
            List<MedicalRecord> records = medicalRecordService.getMedicalRecordsByAppointment(appointmentId);
            return ResponseEntity.ok(records);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> updateMedicalRecord(
            @PathVariable String id,
            @RequestBody MedicalRecordRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            
            MedicalRecord updates = MedicalRecord.builder()
                    .chiefComplaint(req.getChiefComplaint())
                    .presentIllnessHistory(req.getPresentIllnessHistory())
                    .pastMedicalHistory(req.getPastMedicalHistory())
                    .familyHistory(req.getFamilyHistory())
                    .socialHistory(req.getSocialHistory())
                    .vitalSigns(req.getVitalSigns())
                    .examinationFindings(req.getExaminationFindings())
                    .systemicExamination(req.getSystemicExamination())
                    .diagnoses(req.getDiagnoses())
                    .primaryDiagnosis(req.getPrimaryDiagnosis())
                    .secondaryDiagnosis(req.getSecondaryDiagnosis())
                    .treatmentPlan(req.getTreatmentPlan())
                    .followUpInstructions(req.getFollowUpInstructions())
                    .followUpDate(req.getFollowUpDate())
                    .documentUrls(req.getDocumentUrls())
                    .build();
            
            MedicalRecord updated = medicalRecordService.updateMedicalRecord(id, updates, userId);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Prescriptions ─────────────────────────────────────────────────────────

    @PostMapping("/prescriptions")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> createPrescription(
            @Valid @RequestBody PrescriptionRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            
            Prescription prescription = Prescription.builder()
                    .patientId(req.getPatientId())
                    .patientName(req.getPatientName())
                    .doctorId(req.getDoctorId())
                    .doctorName(req.getDoctorName())
                    .appointmentId(req.getAppointmentId())
                    .medicalRecordId(req.getMedicalRecordId())
                    .hospitalId(req.getHospitalId())
                    .hospitalName(req.getHospitalName())
                    .prescriptionDate(req.getPrescriptionDate() != null ? req.getPrescriptionDate() : java.time.LocalDate.now().toString())
                    .medications(req.getMedications())
                    .generalInstructions(req.getGeneralInstructions())
                    .warningNotes(req.getWarningNotes())
                    .build();
            
            Prescription saved = medicalRecordService.createPrescription(prescription, userId);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/prescriptions/patient/{patientId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN', 'PATIENT')")
    public ResponseEntity<?> getPatientPrescriptions(
            @PathVariable String patientId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String role = extractRole(authHeader);
            if ("ROLE_PATIENT".equals(role)) {
                String tokenPatientId = extractPatientId(authHeader);
                if (tokenPatientId == null || !tokenPatientId.equals(patientId)) {
                    return ResponseEntity.status(403).body("Access denied: You can only view your own prescriptions");
                }
            }
            
            List<Prescription> prescriptions = medicalRecordService.getPatientPrescriptions(patientId);
            return ResponseEntity.ok(prescriptions);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/prescriptions/{id}/dispense")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<?> dispensePrescription(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            Prescription dispensed = medicalRecordService.dispensePrescription(id, userId);
            return ResponseEntity.ok(dispensed);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Allergies ─────────────────────────────────────────────────────────────

    @PostMapping("/allergies")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> addAllergy(
            @Valid @RequestBody AllergyRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            
            Allergy allergy = Allergy.builder()
                    .patientId(req.getPatientId())
                    .patientName(req.getPatientName())
                    .allergen(req.getAllergen())
                    .allergenType(req.getAllergenType())
                    .severity(req.getSeverity())
                    .reaction(req.getReaction())
                    .reactionDescription(req.getReactionDescription())
                    .onsetDate(req.getOnsetDate())
                    .reportedBy(req.getReportedBy())
                    .notes(req.getNotes())
                    .emergencyInstructions(req.getEmergencyInstructions())
                    .build();
            
            Allergy saved = medicalRecordService.addAllergy(allergy, userId);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/allergies/patient/{patientId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN', 'PATIENT')")
    public ResponseEntity<?> getPatientAllergies(
            @PathVariable String patientId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String role = extractRole(authHeader);
            if ("ROLE_PATIENT".equals(role)) {
                String tokenPatientId = extractPatientId(authHeader);
                if (tokenPatientId == null || !tokenPatientId.equals(patientId)) {
                    return ResponseEntity.status(403).body("Access denied: You can only view your own allergies");
                }
            }
            
            List<Allergy> allergies = medicalRecordService.getPatientAllergies(patientId);
            return ResponseEntity.ok(allergies);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/allergies/{id}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> updateAllergy(
            @PathVariable String id,
            @RequestBody AllergyRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            
            Allergy updates = Allergy.builder()
                    .severity(req.getSeverity())
                    .reaction(req.getReaction())
                    .reactionDescription(req.getReactionDescription())
                    .notes(req.getNotes())
                    .emergencyInstructions(req.getEmergencyInstructions())
                    .build();
            
            Allergy updated = medicalRecordService.updateAllergy(id, updates, userId);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/allergies/{id}/deactivate")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> deactivateAllergy(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            medicalRecordService.deactivateAllergy(id, userId);
            return ResponseEntity.ok().body("Allergy deactivated successfully");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Lab Tests ────────────────────────────────────────────────────────────

    @PostMapping("/lab-tests")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> requestLabTest(
            @Valid @RequestBody LabTestRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            
            LabTest labTest = LabTest.builder()
                    .patientId(req.getPatientId())
                    .patientName(req.getPatientName())
                    .doctorId(req.getDoctorId())
                    .doctorName(req.getDoctorName())
                    .appointmentId(req.getAppointmentId())
                    .medicalRecordId(req.getMedicalRecordId())
                    .hospitalId(req.getHospitalId())
                    .hospitalName(req.getHospitalName())
                    .testName(req.getTestName())
                    .testCategory(req.getTestCategory())
                    .testCode(req.getTestCode())
                    .clinicalIndication(req.getClinicalIndication())
                    .priority(req.getPriority() != null ? req.getPriority() : "ROUTINE")
                    .sampleType(req.getSampleType())
                    .build();
            
            LabTest saved = medicalRecordService.requestLabTest(labTest, userId);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @GetMapping("/lab-tests/patient/{patientId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN', 'PATIENT')")
    public ResponseEntity<?> getPatientLabTests(
            @PathVariable String patientId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String role = extractRole(authHeader);
            if ("ROLE_PATIENT".equals(role)) {
                String tokenPatientId = extractPatientId(authHeader);
                if (tokenPatientId == null || !tokenPatientId.equals(patientId)) {
                    return ResponseEntity.status(403).body("Access denied: You can only view your own lab tests");
                }
            }
            
            List<LabTest> labTests = medicalRecordService.getPatientLabTests(patientId);
            return ResponseEntity.ok(labTests);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PutMapping("/lab-tests/{id}/results")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<?> updateLabTestResult(
            @PathVariable String id,
            @RequestBody LabTestResultRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            
            LabTest resultUpdate = LabTest.builder()
                    .results(req.getResults())
                    .interpretation(req.getInterpretation())
                    .abnormalFlags(req.getAbnormalFlags())
                    .reportUrl(req.getReportUrl())
                    .notes(req.getNotes())
                    .technicianNotes(req.getTechnicianNotes())
                    .build();
            
            LabTest updated = medicalRecordService.updateLabTestResult(id, resultUpdate, userId);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/lab-tests/{id}/review")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<?> reviewLabTest(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String userId = extractUserId(authHeader);
            LabTest reviewed = medicalRecordService.reviewLabTest(id, userId);
            return ResponseEntity.ok(reviewed);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Patient Summary ───────────────────────────────────────────────────────

    @GetMapping("/summary/{patientId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN', 'PATIENT')")
    public ResponseEntity<?> getPatientSummary(
            @PathVariable String patientId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            String role = extractRole(authHeader);
            if ("ROLE_PATIENT".equals(role)) {
                String tokenPatientId = extractPatientId(authHeader);
                if (tokenPatientId == null || !tokenPatientId.equals(patientId)) {
                    return ResponseEntity.status(403).body("Access denied: You can only view your own summary");
                }
            }
            
            MedicalRecordService.PatientSummary summary = medicalRecordService.getPatientSummary(patientId);
            return ResponseEntity.ok(summary);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── JWT Helpers ───────────────────────────────────────────────────────────

    private String extractPatientId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                return jwtTokenProvider.getClaimsFromToken(authHeader.substring(7)).get("patientId", String.class);
            } catch (Exception ignored) {}
        }
        return null;
    }
}
