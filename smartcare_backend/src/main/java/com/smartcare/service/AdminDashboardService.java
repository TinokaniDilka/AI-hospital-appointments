package com.smartcare.service;

import com.smartcare.model.*;
import com.smartcare.repository.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminDashboardService {

    private final AppointmentRepository appointmentRepository;
    private final DoctorRepository doctorRepository;
    private final PatientRepository patientRepository;
    private final StaffRepository staffRepository;
    private final PaymentRepository paymentRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final AuditLogRepository auditLogRepository;
    private final MongoTemplate mongoTemplate;

    // ── Dashboard Statistics ───────────────────────────────────────────────────

    public DashboardStats getDashboardStats() {
        long totalAppointments = appointmentRepository.count();
        long totalDoctors = doctorRepository.count();
        long totalPatients = patientRepository.count();
        long totalStaff = staffRepository.count();
        long totalPayments = paymentRepository.count();
        
        // Today's appointments
        String today = LocalDate.now().toString();
        long todayAppointments = appointmentRepository.findByScheduledDate(today).size();
        
        // Active appointments
        long activeAppointments = appointmentRepository.findByDoctorIdAndScheduledDate("", today)
                .stream()
                .filter(apt -> "CONFIRMED".equals(apt.getStatus()) || 
                             "CHECKED_IN".equals(apt.getStatus()) || 
                             "IN_PROGRESS".equals(apt.getStatus()))
                .count();
        
        // Completed appointments today
        long completedToday = appointmentRepository.findByDoctorIdAndScheduledDate("", today)
                .stream()
                .filter(apt -> "COMPLETED".equals(apt.getStatus()))
                .count();
        
        // Total revenue
        List<Payment> allPayments = paymentRepository.findAll();
        double totalRevenue = allPayments.stream()
                .filter(p -> "SUCCEEDED".equals(p.getStatus()))
                .mapToDouble(Payment::getAmount)
                .sum();
        
        // Today's revenue
        LocalDate todayDate = LocalDate.now();
        double todayRevenue = allPayments.stream()
                .filter(p -> "SUCCEEDED".equals(p.getStatus()))
                .filter(p -> p.getCompletedAt() != null)
                .filter(p -> p.getCompletedAt().atZone(java.time.ZoneId.systemDefault()).toLocalDate().equals(todayDate))
                .mapToDouble(Payment::getAmount)
                .sum();
        
        return DashboardStats.builder()
                .totalAppointments(totalAppointments)
                .totalDoctors(totalDoctors)
                .totalPatients(totalPatients)
                .totalStaff(totalStaff)
                .totalPayments(totalPayments)
                .todayAppointments(todayAppointments)
                .activeAppointments(activeAppointments)
                .completedToday(completedToday)
                .totalRevenue(totalRevenue)
                .todayRevenue(todayRevenue)
                .build();
    }

    // ── Appointments with Filters and Pagination ───────────────────────────────

    public Page<Appointment> getAppointmentsWithFilters(
            String dateFrom, String dateTo, String status, String doctorId,
            String patientId, String hospitalId, Pageable pageable) {
        
        Query query = new Query();
        
        if (dateFrom != null && !dateFrom.isEmpty()) {
            query.addCriteria(Criteria.where("scheduledDate").gte(dateFrom));
        }
        if (dateTo != null && !dateTo.isEmpty()) {
            query.addCriteria(Criteria.where("scheduledDate").lte(dateTo));
        }
        if (status != null && !status.isEmpty()) {
            query.addCriteria(Criteria.where("status").is(status));
        }
        if (doctorId != null && !doctorId.isEmpty()) {
            query.addCriteria(Criteria.where("doctorId").is(doctorId));
        }
        if (patientId != null && !patientId.isEmpty()) {
            query.addCriteria(Criteria.where("patientId").is(patientId));
        }
        if (hospitalId != null && !hospitalId.isEmpty()) {
            query.addCriteria(Criteria.where("branchId").is(hospitalId));
        }
        
        // Apply pagination
        long total = mongoTemplate.count(query, Appointment.class);
        query.with(pageable);
        List<Appointment> appointments = mongoTemplate.find(query, Appointment.class);
        
        return new PageImpl<>(appointments, pageable, total);
    }

    // ── Doctors with Filters ───────────────────────────────────────────────────

    public Page<Doctor> getDoctorsWithFilters(
            String department, String hospitalId, Boolean active, Pageable pageable) {
        
        Query query = new Query();
        
        if (department != null && !department.isEmpty()) {
            query.addCriteria(Criteria.where("departmentName").regex(department, "i"));
        }
        if (hospitalId != null && !hospitalId.isEmpty()) {
            query.addCriteria(Criteria.where("branchId").is(hospitalId));
        }
        if (active != null) {
            query.addCriteria(Criteria.where("active").is(active));
        }
        
        long total = mongoTemplate.count(query, Doctor.class);
        query.with(pageable);
        List<Doctor> doctors = mongoTemplate.find(query, Doctor.class);
        
        return new PageImpl<>(doctors, pageable, total);
    }

    // ── Patients with Filters ─────────────────────────────────────────────────

    public Page<Patient> getPatientsWithFilters(
            String name, String email, String phone, Pageable pageable) {
        
        Query query = new Query();
        
        if (name != null && !name.isEmpty()) {
            query.addCriteria(Criteria.where("fullName").regex(name, "i"));
        }
        if (email != null && !email.isEmpty()) {
            query.addCriteria(Criteria.where("email").regex(email, "i"));
        }
        if (phone != null && !phone.isEmpty()) {
            query.addCriteria(Criteria.where("phoneNumber").regex(phone, "i"));
        }
        
        long total = mongoTemplate.count(query, Patient.class);
        query.with(pageable);
        List<Patient> patients = mongoTemplate.find(query, Patient.class);
        
        return new PageImpl<>(patients, pageable, total);
    }

    // ── Payments with Filters ─────────────────────────────────────────────────

    public Page<Payment> getPaymentsWithFilters(
            String dateFrom, String dateTo, String status, String doctorId,
            String patientId, Pageable pageable) {
        
        Query query = new Query();
        
        if (dateFrom != null && !dateFrom.isEmpty()) {
            query.addCriteria(Criteria.where("createdAt").gte(java.time.Instant.parse(dateFrom + "T00:00:00Z")));
        }
        if (dateTo != null && !dateTo.isEmpty()) {
            query.addCriteria(Criteria.where("createdAt").lte(java.time.Instant.parse(dateTo + "T23:59:59Z")));
        }
        if (status != null && !status.isEmpty()) {
            query.addCriteria(Criteria.where("status").is(status));
        }
        if (doctorId != null && !doctorId.isEmpty()) {
            query.addCriteria(Criteria.where("doctorId").is(doctorId));
        }
        if (patientId != null && !patientId.isEmpty()) {
            query.addCriteria(Criteria.where("patientId").is(patientId));
        }
        
        long total = mongoTemplate.count(query, Payment.class);
        query.with(pageable);
        List<Payment> payments = mongoTemplate.find(query, Payment.class);
        
        return new PageImpl<>(payments, pageable, total);
    }

    // ── Audit Logs with Filters ───────────────────────────────────────────────

    public Page<AuditLog> getAuditLogsWithFilters(
            String dateFrom, String dateTo, String actor, String action,
            String entityType, Pageable pageable) {
        
        Query query = new Query();
        
        if (dateFrom != null && !dateFrom.isEmpty()) {
            query.addCriteria(Criteria.where("timestamp").gte(java.time.Instant.parse(dateFrom + "T00:00:00Z")));
        }
        if (dateTo != null && !dateTo.isEmpty()) {
            query.addCriteria(Criteria.where("timestamp").lte(java.time.Instant.parse(dateTo + "T23:59:59Z")));
        }
        if (actor != null && !actor.isEmpty()) {
            query.addCriteria(Criteria.where("actorId").regex(actor, "i"));
        }
        if (action != null && !action.isEmpty()) {
            query.addCriteria(Criteria.where("action").regex(action, "i"));
        }
        if (entityType != null && !entityType.isEmpty()) {
            query.addCriteria(Criteria.where("entityType").is(entityType));
        }
        
        // Sort by timestamp descending
        query.with(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "timestamp"));
        
        long total = mongoTemplate.count(query, AuditLog.class);
        query.with(pageable);
        List<AuditLog> logs = mongoTemplate.find(query, AuditLog.class);
        
        return new PageImpl<>(logs, pageable, total);
    }

    // ── Export Data (CSV format) ─────────────────────────────────────────────

    public String exportAppointmentsToCSV(String dateFrom, String dateTo, String status) {
        List<Appointment> appointments = getAppointmentsWithFilters(dateFrom, dateTo, status, null, null, null, 
                org.springframework.data.domain.PageRequest.of(0, 10000)).getContent();
        
        StringBuilder csv = new StringBuilder();
        csv.append("Appointment ID,Patient Name,Doctor Name,Date,Time Slot,Status,Payment Status,Amount\n");
        
        for (Appointment apt : appointments) {
            csv.append(apt.getAppointmentId()).append(",");
            csv.append(apt.getPatientName()).append(",");
            csv.append(apt.getDoctorName()).append(",");
            csv.append(apt.getScheduledDate()).append(",");
            csv.append(apt.getTimeSlot()).append(",");
            csv.append(apt.getStatus()).append(",");
            csv.append(apt.getPaymentStatus()).append(",");
            csv.append(apt.getTotalAmount()).append("\n");
        }
        
        return csv.toString();
    }

    public String exportPaymentsToCSV(String dateFrom, String dateTo, String status) {
        List<Payment> payments = getPaymentsWithFilters(dateFrom, dateTo, status, null, null, 
                org.springframework.data.domain.PageRequest.of(0, 10000)).getContent();
        
        StringBuilder csv = new StringBuilder();
        csv.append("Payment ID,Appointment ID,Patient Name,Doctor Name,Amount,Currency,Status,Completed At\n");
        
        for (Payment payment : payments) {
            csv.append(payment.getId()).append(",");
            csv.append(payment.getAppointmentNumber()).append(",");
            csv.append(payment.getPatientName()).append(",");
            csv.append(payment.getDoctorName()).append(",");
            csv.append(payment.getAmount()).append(",");
            csv.append(payment.getCurrency()).append(",");
            csv.append(payment.getStatus()).append(",");
            csv.append(payment.getCompletedAt() != null ? payment.getCompletedAt().toString() : "").append("\n");
        }
        
        return csv.toString();
    }

    public String exportDoctorsToCSV(String department, String hospitalId) {
        List<Doctor> doctors = getDoctorsWithFilters(department, hospitalId, null, 
                org.springframework.data.domain.PageRequest.of(0, 10000)).getContent();
        
        StringBuilder csv = new StringBuilder();
        csv.append("Doctor ID,Name,Department,Specialization,Email,Phone,Active,Session Active\n");
        
        for (Doctor doctor : doctors) {
            csv.append(doctor.getId()).append(",");
            csv.append(doctor.getDoctorName()).append(",");
            csv.append(doctor.getDepartmentName()).append(",");
            csv.append(doctor.getSpecialization()).append(",");
            csv.append(doctor.getEmail()).append(",");
            csv.append(doctor.getPhoneNumber()).append(",");
            csv.append(doctor.isActive()).append(",");
            csv.append(doctor.isSessionActive()).append("\n");
        }
        
        return csv.toString();
    }

    // ── Notification Management ────────────────────────────────────────────────

    public List<NotificationLog> getHospitalNotifications(String hospitalId, boolean unreadOnly) {
        List<NotificationLog> allNotifications = new ArrayList<>();
        // This would typically query by hospital/branch
        // For now, return all notifications filtered by read status
        if (unreadOnly) {
            return allNotifications.stream().filter(n -> !n.isRead()).collect(Collectors.toList());
        }
        return allNotifications;
    }

    public NotificationLog sendHospitalNotification(String hospitalId, String title, String body, String type) {
        // In a real implementation, this would send to all patients/doctors in the hospital
        // For now, create a sample notification
        NotificationLog notification = NotificationLog.builder()
                .title(title)
                .body(body)
                .type(type)
                .isRead(false)
                .build();
        
        return notification;
    }

    // ── DTOs ──────────────────────────────────────────────────────────────────

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class DashboardStats {
        private long totalAppointments;
        private long totalDoctors;
        private long totalPatients;
        private long totalStaff;
        private long totalPayments;
        private long todayAppointments;
        private long activeAppointments;
        private long completedToday;
        private double totalRevenue;
        private double todayRevenue;
    }
}
