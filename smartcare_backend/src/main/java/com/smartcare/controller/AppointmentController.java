package com.smartcare.controller;

import com.smartcare.model.Appointment;
import com.smartcare.repository.AppointmentRepository;
import com.smartcare.security.JwtTokenProvider;
import com.smartcare.service.*;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/appointments")
@RequiredArgsConstructor
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentSchedulerService appointmentSchedulerService;
    private final NotificationService notificationService;
    private final QueueService queueService;
    private final AuditLogService auditLogService;
    private final JwtTokenProvider jwtTokenProvider;

    // ── Request DTOs ─────────────────────────────────────────────────────────

    @Data
    public static class BookingRequest {
        @NotBlank(message = "Patient ID is required")
        private String patientId;
        @NotBlank(message = "Patient name is required")
        private String patientName;
        @NotBlank(message = "Doctor ID is required")
        private String doctorId;
        @NotBlank(message = "Preferred date is required")
        private String preferredDate;
        @NotBlank(message = "Time slot is required")
        private String timeSlot;
        private double totalAmount = 0.0; // 0 means use the doctor's consultation fee
    }

    @Data
    public static class PaymentRequest {
        @NotBlank(message = "Appointment ID is required")
        private String appointmentId;
        private String paymentMethod;
        private String transactionId;
    }

    @Data
    public static class CancelRequest {
        private String reason;
    }

    @Data
    public static class CompleteConsultationRequest {
        private String notes;
    }

    @Data
    public static class StatusUpdateRequest {
        private String status;
    }

    @Data
    public static class RescheduleRequest {
        @NotBlank(message = "New date is required")
        private String newDate;
        @NotBlank(message = "New time slot is required")
        private String newTimeSlot;
    }

    /** Valid statuses that PUT /{id}/status may accept. */
    private static final Set<String> ALLOWED_STATUS_UPDATES = Set.of(
            "CONFIRMED", "CHECKED_IN", "IN_PROGRESS", "COMPLETED", "NO_SHOW",
            "CANCELLED", "WAITLISTED", "PENDING_PAYMENT"
    );

    // ── JWT helpers ───────────────────────────────────────────────────────────

    private String extractPatientId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                return jwtTokenProvider.getClaimsFromToken(authHeader.substring(7))
                        .get("patientId", String.class);
            } catch (Exception ignored) {}
        }
        return null;
    }

    private String extractUserId(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            try {
                return jwtTokenProvider.getClaimsFromToken(authHeader.substring(7))
                        .get("userId", String.class);
            } catch (Exception ignored) {}
        }
        return null;
    }

    // ── GET /appointments ─────────────────────────────────────────────────────

    @GetMapping
    public ResponseEntity<List<Appointment>> getAppointments(
            @RequestParam(required = false) String patientId,
            @RequestParam(required = false) String doctorId,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String status,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        // If patientId not supplied, resolve from JWT
        String resolvedPatientId = patientId;
        if ((resolvedPatientId == null || resolvedPatientId.isEmpty()) && authHeader != null) {
            String tokenPatientId = extractPatientId(authHeader);
            if (tokenPatientId != null) resolvedPatientId = tokenPatientId;
        }

        if (resolvedPatientId != null && !resolvedPatientId.isEmpty())
            return ResponseEntity.ok(appointmentRepository.findByPatientId(resolvedPatientId));
        if (doctorId != null && !doctorId.isEmpty())
            return ResponseEntity.ok(appointmentRepository.findByDoctorId(doctorId));
        if (date != null && !date.isEmpty())
            return ResponseEntity.ok(appointmentRepository.findByScheduledDate(date));
        if (status != null && !status.isEmpty())
            return ResponseEntity.ok(appointmentRepository.findByStatus(status));
        return ResponseEntity.ok(appointmentRepository.findAll());
    }

    // ── GET /appointments/slots ───────────────────────────────────────────────

    @GetMapping("/slots")
    public ResponseEntity<List<String>> getAvailableSlots(
            @RequestParam String doctorId,
            @RequestParam String date
    ) {
        // Reject past dates
        try {
            if (LocalDate.parse(date).isBefore(LocalDate.now())) {
                return ResponseEntity.badRequest().build();
            }
        } catch (Exception ignored) {}
        return ResponseEntity.ok(appointmentService.getAvailableSlots(doctorId, date));
    }

    // ── POST /book ────────────────────────────────────────────────────────────

    /**
     * Validates capacity + slot, then creates a PENDING_PAYMENT appointment.
     * The scheduler is NOT called here — it runs after payment confirmation.
     */
    @PostMapping("/book")
    public ResponseEntity<?> bookAppointment(@Valid @RequestBody BookingRequest req) {
        // Reject past dates
        try {
            if (LocalDate.parse(req.getPreferredDate()).isBefore(LocalDate.now())) {
                return ResponseEntity.badRequest().body("Cannot book appointments for past dates.");
            }
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Invalid date format. Use YYYY-MM-DD.");
        }

        try {
            Appointment saved = appointmentService.reserveSlot(
                    req.getPatientId(), req.getPatientName(), req.getDoctorId(),
                    req.getPreferredDate(), req.getTimeSlot(), req.getTotalAmount()
            );
            auditLogService.logAppointmentAction(req.getPatientId(), "PATIENT",
                    "APPOINTMENT_BOOK", saved.getAppointmentId(),
                    "Slot reserved on " + req.getPreferredDate() + " at " + req.getTimeSlot());
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── POST /appointments/{id}/pay  (matches frontend api.js) ───────────────
    // ── POST /confirm-payment        (legacy endpoint kept for compatibility) ─

    @PostMapping("/{id}/pay")
    public ResponseEntity<?> payAppointment(
            @PathVariable String id,
            @RequestBody(required = false) PaymentRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        return handlePaymentConfirmation(id, req, authHeader);
    }

    @PostMapping("/confirm-payment")
    public ResponseEntity<?> confirmPayment(
            @Valid @RequestBody PaymentRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        return handlePaymentConfirmation(req.getAppointmentId(), req, authHeader);
    }

    private ResponseEntity<?> handlePaymentConfirmation(String id, PaymentRequest req, String authHeader) {
        try {
            Appointment apt = appointmentService.findById(id);

            // Ownership check: patients can only pay for their own appointments
            String tokenPatientId = extractPatientId(authHeader);
            if (tokenPatientId != null && !tokenPatientId.equals(apt.getPatientId())) {
                return ResponseEntity.status(403).body("You can only pay for your own appointments.");
            }

            if ("PAID".equals(apt.getPaymentStatus())) {
                return ResponseEntity.badRequest().body("Payment has already been confirmed.");
            }

            apt.setPaymentStatus("PAID");
            apt.setAmountPaid(apt.getTotalAmount());
            if (req != null && req.getTransactionId() != null) {
                apt.setPaymentTransactionId(req.getTransactionId());
            }

            appointmentService.addHistory(apt, "PAYMENT_CONFIRMED",
                    "Payment confirmed via " + (req != null && req.getPaymentMethod() != null
                            ? req.getPaymentMethod() : "online"),
                    "PATIENT");

            Appointment saved = appointmentRepository.save(apt);

            // Now trigger scheduling (confirms the appointment and assigns queue position)
            appointmentSchedulerService.scheduleAppointmentsForDoctor(apt.getDoctorId());

            // Reload to pick up any changes made by the scheduler
            Appointment updated = appointmentService.findById(saved.getAppointmentId());

            auditLogService.logAppointmentAction(apt.getPatientId(), "PATIENT",
                    "PAYMENT_CONFIRMED", apt.getAppointmentId(),
                    "Amount: " + apt.getTotalAmount());

            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── POST /{id}/cancel ─────────────────────────────────────────────────────

    @PostMapping("/{id}/cancel")
    public ResponseEntity<?> cancelAppointment(
            @PathVariable String id,
            @RequestBody(required = false) CancelRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        try {
            Appointment apt = appointmentService.findById(id);

            // Ownership check for patients
            String tokenPatientId = extractPatientId(authHeader);
            if (tokenPatientId != null && !tokenPatientId.equals(apt.getPatientId())) {
                return ResponseEntity.status(403).body("You can only cancel your own appointments.");
            }

            if ("COMPLETED".equals(apt.getStatus()) || "CANCELLED".equals(apt.getStatus())) {
                return ResponseEntity.badRequest().body("Cannot cancel a completed or already cancelled appointment.");
            }

            // Cancellation policy: cannot cancel within 2 hours of appointment
            String aptDate = apt.getScheduledDate() != null ? apt.getScheduledDate() : apt.getPreferredDate();
            if (aptDate != null) {
                LocalDate appointmentDate = LocalDate.parse(aptDate);
                LocalDate today = LocalDate.now();
                if (appointmentDate.isEqual(today)) {
                    return ResponseEntity.badRequest().body("Cannot cancel appointments on the same day. Please contact the hospital directly.");
                }
            }

            String reason = req != null && req.getReason() != null
                    ? req.getReason() : "Patient requested cancellation";

            Appointment saved = appointmentService.cancelAppointment(id, reason);
            notificationService.sendAppointmentCancelled(saved, reason);

            // Promote next waitlisted patient for the freed date
            appointmentSchedulerService.promoteWaitlisted(apt.getDoctorId(), apt.getScheduledDate());

            auditLogService.logAppointmentAction(
                    tokenPatientId != null ? tokenPatientId : "SYSTEM",
                    "PATIENT", "APPOINTMENT_CANCEL", saved.getAppointmentId(), reason);

            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── POST /{id}/reschedule ─────────────────────────────────────────────────

    @PostMapping("/{id}/reschedule")
    public ResponseEntity<?> rescheduleAppointment(
            @PathVariable String id,
            @Valid @RequestBody RescheduleRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        try {
            Appointment apt = appointmentService.findById(id);

            String tokenPatientId = extractPatientId(authHeader);
            if (tokenPatientId != null && !tokenPatientId.equals(apt.getPatientId())) {
                return ResponseEntity.status(403).body("You can only reschedule your own appointments.");
            }

            if ("COMPLETED".equals(apt.getStatus()) || "CANCELLED".equals(apt.getStatus())) {
                return ResponseEntity.badRequest().body("Cannot reschedule a completed or cancelled appointment.");
            }

            // Reschedule policy: maximum 3 reschedules per appointment
            if (apt.getRescheduleCount() >= 3) {
                return ResponseEntity.badRequest().body("Maximum reschedule limit (3) reached for this appointment.");
            }

            // Reject past dates
            try {
                if (LocalDate.parse(req.getNewDate()).isBefore(LocalDate.now())) {
                    return ResponseEntity.badRequest().body("Cannot reschedule to a past date.");
                }
            } catch (Exception e) {
                return ResponseEntity.badRequest().body("Invalid date format.");
            }

            String oldDate = apt.getScheduledDate() != null ? apt.getScheduledDate() : apt.getPreferredDate();

            // Delegate to service: cancels old slot, runs availability checks, books new slot
            Appointment saved = appointmentService.rescheduleAppointment(id, req.getNewDate(), req.getNewTimeSlot());

            notificationService.sendRescheduledNotification(saved, oldDate, req.getNewDate());

            // Promote waitlisted for the freed old date
            appointmentSchedulerService.promoteWaitlisted(apt.getDoctorId(), oldDate);

            // Sync new appointment into the queue for the new date
            queueService.syncAppointmentToQueue(saved);

            auditLogService.logAppointmentAction(
                    tokenPatientId != null ? tokenPatientId : "SYSTEM",
                    "PATIENT", "APPOINTMENT_RESCHEDULE", saved.getAppointmentId(),
                    "From " + oldDate + " to " + req.getNewDate() + " at " + req.getNewTimeSlot());

            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── POST /{id}/check-in ───────────────────────────────────────────────────

    @PostMapping("/{id}/check-in")
    public ResponseEntity<?> checkInAppointment(
            @PathVariable String id,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        try {
            Appointment apt = appointmentService.findById(id);

            String tokenPatientId = extractPatientId(authHeader);
            if (tokenPatientId != null && !tokenPatientId.equals(apt.getPatientId())) {
                return ResponseEntity.status(403).body("You can only check in to your own appointments.");
            }

            // Accept CONFIRMED and IN_PROGRESS:
            // The hourly scheduler may have already flipped CONFIRMED → IN_PROGRESS,
            // so we must accept IN_PROGRESS here too or patients will always be rejected.
            if (!"CONFIRMED".equals(apt.getStatus()) && !"IN_PROGRESS".equals(apt.getStatus())) {
                return ResponseEntity.badRequest().body(
                        "Check-in is only allowed for confirmed or in-progress appointments (current: " + apt.getStatus() + ").");
            }

            String today = LocalDate.now().toString();
            String aptDate = apt.getScheduledDate() != null ? apt.getScheduledDate() : apt.getPreferredDate();
            if (!today.equals(aptDate)) {
                return ResponseEntity.badRequest().body("You can only check in on the day of your appointment (" + aptDate + ").");
            }

            if ("PAID".equals(apt.getPaymentStatus()) == false) {
                return ResponseEntity.badRequest().body("Payment must be completed before check-in.");
            }

            apt.setStatus("CHECKED_IN");
            apt.setCheckedInAt(Instant.now());
            appointmentService.addHistory(apt, "CHECKED_IN", "Patient checked in at the hospital", "PATIENT");
            Appointment saved = appointmentRepository.save(apt);

            // Sync to queue so this patient appears as checked-in and next-to-call
            queueService.syncAppointmentToQueue(saved);

            auditLogService.logAppointmentAction(
                    apt.getPatientId(), "PATIENT", "APPOINTMENT_CHECK_IN", apt.getAppointmentId(), "Checked in");

            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── POST /{id}/complete ───────────────────────────────────────────────────

    @PostMapping("/{id}/complete")
    public ResponseEntity<?> completeConsultation(
            @PathVariable String id,
            @RequestBody(required = false) CompleteConsultationRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        try {
            Appointment apt = appointmentService.findById(id);

            apt.setStatus("COMPLETED");
            apt.setCompletedAt(Instant.now());
            String notes = req != null && req.getNotes() != null ? req.getNotes() : "Consultation completed";
            appointmentService.addHistory(apt, "COMPLETED", notes, "DOCTOR");

            Appointment saved = appointmentRepository.save(apt);
            notificationService.sendAppointmentCompleted(saved);

            // Sync queue item to COMPLETED
            queueService.syncAppointmentToQueue(saved);

            // Try to schedule next waiting patients
            appointmentSchedulerService.scheduleAppointmentsForDoctor(apt.getDoctorId());

            String actor = extractUserId(authHeader);
            auditLogService.logAppointmentAction(
                    actor != null ? actor : "DOCTOR", "DOCTOR",
                    "APPOINTMENT_COMPLETE", apt.getAppointmentId(), notes);

            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── PUT /{id}/status ──────────────────────────────────────────────────────

    @PutMapping("/{id}/status")
    public ResponseEntity<?> updateAppointmentStatus(
            @PathVariable String id,
            @RequestBody StatusUpdateRequest req,
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (req.getStatus() == null || req.getStatus().trim().isEmpty()) {
            return ResponseEntity.badRequest().body("Status is required.");
        }
        String newStatus = req.getStatus().trim().toUpperCase();
        if (!ALLOWED_STATUS_UPDATES.contains(newStatus)) {
            return ResponseEntity.badRequest()
                    .body("Invalid status. Allowed: " + ALLOWED_STATUS_UPDATES);
        }

        try {
            Appointment apt = appointmentService.findById(id);
            apt.setStatus(newStatus);
            appointmentService.addHistory(apt, newStatus, "Status updated manually", "SYSTEM");
            Appointment saved = appointmentRepository.save(apt);
            queueService.syncAppointmentToQueue(saved);

            String actor = extractUserId(authHeader);
            auditLogService.logAppointmentAction(
                    actor != null ? actor : "SYSTEM", "SYSTEM",
                    "STATUS_UPDATE", apt.getAppointmentId(), "New status: " + newStatus);

            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── GET /doctors/{id}/daily-counts ────────────────────────────────────────

    @GetMapping("/doctors/{id}/daily-counts")
    public ResponseEntity<Map<String, Integer>> getDailyAppointmentCounts(
            @PathVariable String id,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate
    ) {
        if (startDate == null || startDate.isEmpty()) startDate = LocalDate.now().toString();
        if (endDate   == null || endDate.isEmpty())   endDate   = LocalDate.now().plusDays(6).toString();
        return ResponseEntity.ok(appointmentSchedulerService.getDailyAppointmentCounts(id, startDate, endDate));
    }
}