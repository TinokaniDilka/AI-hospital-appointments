package com.smartcare.scheduler;

import com.smartcare.model.Appointment;
import com.smartcare.repository.AppointmentRepository;
import com.smartcare.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentStatusScheduler {

    private final AppointmentRepository appointmentRepository;
    private final NotificationService notificationService;

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /**
     * Runs every hour at minute 0.
     *
     * Previous behaviour: flipped CONFIRMED → IN_PROGRESS for all today's appointments.
     * BUG: This made check-in impossible (check-in only accepted CONFIRMED).
     *
     * Fixed behaviour: flip CHECKED_IN → IN_PROGRESS.
     * Patients who have physically arrived (CHECKED_IN) are now in-progress;
     * patients who are CONFIRMED but not yet arrived remain CONFIRMED and can still check in.
     */
    @Scheduled(cron = "0 0 * * * ?") // Every hour at :00
    public void updateAppointmentStatuses() {
        log.info("Running appointment status update scheduler");
        String today = LocalDate.now().format(DATE_FORMATTER);

        // CHECKED_IN → IN_PROGRESS (patient is in the building; advance to in-progress)
        List<Appointment> checkedInToday = appointmentRepository.findByScheduledDateAndStatus(today, "CHECKED_IN");
        checkedInToday.forEach(apt -> {
            apt.setStatus("IN_PROGRESS");
            if (apt.getStatusHistory() == null) apt.setStatusHistory(new java.util.ArrayList<>());
            apt.getStatusHistory().add(new Appointment.StatusHistory(
                    "IN_PROGRESS", "Patient was checked in; status advanced automatically", Instant.now(), "SYSTEM"));
            appointmentRepository.save(apt);
            notificationService.sendAppointmentInProgress(apt);
            log.info("Advanced appointment {} to IN_PROGRESS", apt.getAppointmentId());
        });

        log.info("Appointment status update scheduler completed ({} updated)", checkedInToday.size());
    }

    /**
     * Runs every hour.
     *
     * Sends reminder notifications for upcoming appointments:
     * - 24 hours before appointment
     * - 1 hour before appointment
     */
    @Scheduled(cron = "0 0 * * * ?") // Every hour at :00
    public void sendAppointmentReminders() {
        log.info("Running appointment reminder check");
        String today = LocalDate.now().format(DATE_FORMATTER);
        String tomorrow = LocalDate.now().plusDays(1).format(DATE_FORMATTER);
        Instant now = Instant.now();
        Instant oneHourFromNow = now.plusSeconds(3600);

        // Check for appointments tomorrow (24-hour reminder)
        List<Appointment> tomorrowAppointments = appointmentRepository.findByScheduledDate(tomorrow);
        int reminders24h = 0;
        for (Appointment apt : tomorrowAppointments) {
            if ("CONFIRMED".equals(apt.getStatus()) && "PAID".equals(apt.getPaymentStatus())) {
                // Check if we haven't sent a 24h reminder yet (simple check: no reminder history)
                boolean alreadyReminded = apt.getStatusHistory() != null &&
                        apt.getStatusHistory().stream()
                                .anyMatch(h -> "24H_REMINDER".equals(h.getStatus()));
                if (!alreadyReminded) {
                    notificationService.sendAppointmentReminder(apt, "24h");
                    addHistory(apt, "24H_REMINDER", "24-hour reminder sent", "SYSTEM");
                    appointmentRepository.save(apt);
                    reminders24h++;
                    log.info("Sent 24h reminder for appointment {}", apt.getAppointmentId());
                }
            }
        }

        // Check for appointments today within the next hour (1-hour reminder)
        List<Appointment> todayAppointments = appointmentRepository.findByScheduledDate(today);
        int reminders1h = 0;
        for (Appointment apt : todayAppointments) {
            if ("CONFIRMED".equals(apt.getStatus()) && "PAID".equals(apt.getPaymentStatus())) {
                // Parse time slot to check if within next hour
                String timeSlot = apt.getTimeSlot();
                if (timeSlot != null && timeSlot.contains(" - ")) {
                    String startTime = timeSlot.split(" - ")[0];
                    try {
                        LocalTime slotTime = LocalTime.parse(startTime);
                        LocalTime nowTime = LocalTime.now();
                        LocalTime oneHourLater = nowTime.plusHours(1);
                        
                        if (!slotTime.isBefore(nowTime) && !slotTime.isAfter(oneHourLater)) {
                            boolean alreadyReminded = apt.getStatusHistory() != null &&
                                    apt.getStatusHistory().stream()
                                            .anyMatch(h -> "1H_REMINDER".equals(h.getStatus()));
                            if (!alreadyReminded) {
                                notificationService.sendAppointmentReminder(apt, "1h");
                                addHistory(apt, "1H_REMINDER", "1-hour reminder sent", "SYSTEM");
                                appointmentRepository.save(apt);
                                reminders1h++;
                                log.info("Sent 1h reminder for appointment {}", apt.getAppointmentId());
                            }
                        }
                    } catch (Exception e) {
                        log.warn("Failed to parse time slot for appointment {}: {}", apt.getAppointmentId(), timeSlot);
                    }
                }
            }
        }

        if (reminders24h > 0 || reminders1h > 0) {
            log.info("Reminder check: {} 24h reminders, {} 1h reminders sent", reminders24h, reminders1h);
        }
    }

    /**
     * Runs every 5 minutes.
     *
     * Expires unpaid PENDING_PAYMENT appointments that have passed their payment expiry time.
     * Status changes to CANCELLED and the slot is freed.
     */
    @Scheduled(cron = "0 */5 * * * ?") // Every 5 minutes
    public void expireUnpaidAppointments() {
        log.info("Running unpaid appointment expiry check");
        Instant now = Instant.now();

        List<Appointment> pendingPayment = appointmentRepository.findByStatus("PENDING_PAYMENT");
        int expired = 0;

        for (Appointment apt : pendingPayment) {
            if (apt.getPaymentExpiresAt() != null && now.isAfter(apt.getPaymentExpiresAt())) {
                apt.setStatus("CANCELLED");
                apt.setCancellationReason("Payment expired");
                addHistory(apt, "CANCELLED", "Payment expired — slot released", "SYSTEM");
                appointmentRepository.save(apt);
                expired++;
                log.info("Expired unpaid appointment {}", apt.getAppointmentId());
            }
        }

        if (expired > 0) {
            log.info("Expired {} unpaid appointment(s)", expired);
        }
    }

    /**
     * Runs daily at midnight.
     *
     * Closes out stale appointments from previous days:
     * - CONFIRMED or CHECKED_IN  → NO_SHOW  (patient never arrived)
     * - IN_PROGRESS              → COMPLETED (session ended without being explicitly closed)
     */
    @Scheduled(cron = "0 0 0 * * ?") // Daily at 00:00
    public void cleanupOldAppointments() {
        log.info("Running daily appointment cleanup");
        String yesterday = LocalDate.now().minusDays(1).format(DATE_FORMATTER);

        // Find all past appointments that are still in an open state
        List<Appointment> allYesterday = appointmentRepository.findByScheduledDate(yesterday);

        int noShows = 0, completions = 0;
        for (Appointment apt : allYesterday) {
            switch (apt.getStatus()) {
                case "CONFIRMED", "CHECKED_IN" -> {
                    apt.setStatus("NO_SHOW");
                    addHistory(apt, "NO_SHOW", "Patient did not complete appointment — auto-closed by scheduler", "SYSTEM");
                    appointmentRepository.save(apt);
                    noShows++;
                    log.info("Marked appointment {} as NO_SHOW", apt.getAppointmentId());
                }
                case "IN_PROGRESS" -> {
                    apt.setStatus("COMPLETED");
                    apt.setCompletedAt(Instant.now());
                    addHistory(apt, "COMPLETED", "Auto-completed by end-of-day scheduler", "SYSTEM");
                    appointmentRepository.save(apt);
                    notificationService.sendAppointmentCompleted(apt);
                    completions++;
                    log.info("Auto-completed appointment {}", apt.getAppointmentId());
                }
                default -> { /* COMPLETED, CANCELLED, NO_SHOW, PENDING_PAYMENT — leave as-is */ }
            }
        }

        log.info("Daily cleanup: {} no-show(s), {} auto-completion(s)", noShows, completions);
    }

    private void addHistory(Appointment apt, String status, String reason, String changedBy) {
        if (apt.getStatusHistory() == null) apt.setStatusHistory(new java.util.ArrayList<>());
        apt.getStatusHistory().add(new Appointment.StatusHistory(status, reason, Instant.now(), changedBy));
    }
}
