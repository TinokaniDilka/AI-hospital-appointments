package com.smartcare.service;

import com.smartcare.model.*;
import com.smartcare.repository.*;
import lombok.AllArgsConstructor;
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
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PatientDashboardService {

    private final AppointmentRepository appointmentRepository;
    private final MedicalRecordRepository medicalRecordRepository;
    private final PaymentRepository paymentRepository;
    private final PrescriptionRepository prescriptionRepository;
    private final AllergyRepository allergyRepository;
    private final MongoTemplate mongoTemplate;

    // ── Patient Statistics ────────────────────────────────────────────────────

    public PatientStats getPatientStats(String patientId) {
        List<Appointment> allAppointments = appointmentRepository.findByPatientId(patientId);
        
        long totalAppointments = allAppointments.size();
        long completedAppointments = allAppointments.stream()
                .filter(apt -> "COMPLETED".equals(apt.getStatus()))
                .count();
        long upcomingAppointments = allAppointments.stream()
                .filter(apt -> apt.getScheduledDate() != null)
                .filter(apt -> {
                    LocalDate aptDate = LocalDate.parse(apt.getScheduledDate());
                    return !aptDate.isBefore(LocalDate.now());
                })
                .filter(apt -> !"CANCELLED".equals(apt.getStatus()) && !"COMPLETED".equals(apt.getStatus()))
                .count();
        long cancelledAppointments = allAppointments.stream()
                .filter(apt -> "CANCELLED".equals(apt.getStatus()))
                .count();
        
        // Total spent
        List<Payment> payments = paymentRepository.findByPatientId(patientId);
        double totalSpent = payments.stream()
                .filter(p -> "SUCCEEDED".equals(p.getStatus()))
                .mapToDouble(Payment::getAmount)
                .sum();
        
        // Active prescriptions
        List<Prescription> prescriptions = prescriptionRepository.findByPatientId(patientId);
        long activePrescriptions = prescriptions.stream()
                .filter(p -> "ACTIVE".equals(p.getStatus()))
                .count();
        
        // Allergies
        List<Allergy> allergies = allergyRepository.findByPatientId(patientId);
        long activeAllergies = allergies.stream()
                .filter(a -> "ACTIVE".equals(a.getStatus()))
                .count();
        
        return new PatientStats(
                totalAppointments, completedAppointments, upcomingAppointments,
                cancelledAppointments, totalSpent, activePrescriptions, activeAllergies
        );
    }

    // ── Medical History ────────────────────────────────────────────────────────

    public List<MedicalRecord> getMedicalHistory(String patientId) {
        return medicalRecordRepository.findByPatientIdOrderByVisitTimestampDesc(patientId);
    }

    public List<MedicalRecord> getMedicalHistoryByDateRange(
            String patientId, String dateFrom, String dateTo) {
        return medicalRecordRepository.findByPatientIdAndDateRange(patientId, dateFrom, dateTo);
    }

    // ── Appointments with Filters ─────────────────────────────────────────────

    public Page<Appointment> getAppointmentsWithFilters(
            String patientId, String dateFrom, String dateTo, String status,
            Pageable pageable) {
        
        Query query = new Query();
        query.addCriteria(Criteria.where("patientId").is(patientId));
        
        if (dateFrom != null && !dateFrom.isEmpty()) {
            query.addCriteria(Criteria.where("scheduledDate").gte(dateFrom));
        }
        if (dateTo != null && !dateTo.isEmpty()) {
            query.addCriteria(Criteria.where("scheduledDate").lte(dateTo));
        }
        if (status != null && !status.isEmpty()) {
            query.addCriteria(Criteria.where("status").is(status));
        }
        
        // Sort by scheduled date descending
        query.with(org.springframework.data.domain.Sort.by(
                org.springframework.data.domain.Sort.Direction.DESC, "scheduledDate"));
        
        long total = mongoTemplate.count(query, Appointment.class);
        query.with(pageable);
        List<Appointment> appointments = mongoTemplate.find(query, Appointment.class);
        
        return new PageImpl<>(appointments, pageable, total);
    }

    // ── Upcoming Appointments ─────────────────────────────────────────────────

    public List<Appointment> getUpcomingAppointments(String patientId) {
        String today = LocalDate.now().toString();
        
        Query query = new Query();
        query.addCriteria(Criteria.where("patientId").is(patientId));
        query.addCriteria(Criteria.where("scheduledDate").gte(today));
        query.addCriteria(Criteria.where("status").nin(
                Arrays.asList("CANCELLED", "COMPLETED", "NO_SHOW")));
        
        query.with(org.springframework.data.domain.Sort.by(
                org.springframework.data.domain.Sort.Direction.ASC, "scheduledDate", "timeSlot"));
        
        return mongoTemplate.find(query, Appointment.class);
    }

    // ── Prescriptions ─────────────────────────────────────────────────────────

    public List<Prescription> getPrescriptions(String patientId) {
        return prescriptionRepository.findByPatientId(patientId);
    }

    public List<Prescription> getActivePrescriptions(String patientId) {
        return prescriptionRepository.findByPatientId(patientId).stream()
                .filter(p -> "ACTIVE".equals(p.getStatus()))
                .collect(Collectors.toList());
    }

    // ── Allergies ────────────────────────────────────────────────────────────

    public List<Allergy> getAllergies(String patientId) {
        return allergyRepository.findByPatientId(patientId);
    }

    public List<Allergy> getActiveAllergies(String patientId) {
        return allergyRepository.findByPatientId(patientId).stream()
                .filter(a -> "ACTIVE".equals(a.getStatus()))
                .collect(Collectors.toList());
    }

    // ── Payment History / Receipts ────────────────────────────────────────────

    public List<Payment> getPaymentHistory(String patientId) {
        return paymentRepository.findByPatientIdOrderByCreatedAtDesc(patientId);
    }

    public Page<Payment> getPaymentHistoryWithFilters(
            String patientId, String dateFrom, String dateTo, String status,
            Pageable pageable) {
        
        Query query = new Query();
        query.addCriteria(Criteria.where("patientId").is(patientId));
        
        if (dateFrom != null && !dateFrom.isEmpty()) {
            query.addCriteria(Criteria.where("createdAt").gte(java.time.Instant.parse(dateFrom + "T00:00:00Z")));
        }
        if (dateTo != null && !dateTo.isEmpty()) {
            query.addCriteria(Criteria.where("createdAt").lte(java.time.Instant.parse(dateTo + "T23:59:59Z")));
        }
        if (status != null && !status.isEmpty()) {
            query.addCriteria(Criteria.where("status").is(status));
        }
        
        // Sort by creation date descending
        query.with(org.springframework.data.domain.Sort.by(
                org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
        
        long total = mongoTemplate.count(query, Payment.class);
        query.with(pageable);
        List<Payment> payments = mongoTemplate.find(query, Payment.class);
        
        return new PageImpl<>(payments, pageable, total);
    }

    // ── Lab Tests ────────────────────────────────────────────────────────────

    public List<LabTest> getLabTests(String patientId) {
        // Assuming LabTestRepository has findByPatientId method
        // For now, return empty list
        return new ArrayList<>();
    }

    // ── Search Doctors ────────────────────────────────────────────────────────

    public Page<Doctor> searchDoctors(
            String name, String specialization, String department,
            String hospitalId, Pageable pageable) {
        
        Query query = new Query();
        
        if (name != null && !name.isEmpty()) {
            query.addCriteria(Criteria.where("doctorName").regex(name, "i"));
        }
        if (specialization != null && !specialization.isEmpty()) {
            query.addCriteria(Criteria.where("specialization").regex(specialization, "i"));
        }
        if (department != null && !department.isEmpty()) {
            query.addCriteria(Criteria.where("departmentName").regex(department, "i"));
        }
        if (hospitalId != null && !hospitalId.isEmpty()) {
            query.addCriteria(Criteria.where("branchId").is(hospitalId));
        }
        
        query.addCriteria(Criteria.where("active").is(true));
        
        long total = mongoTemplate.count(query, Doctor.class);
        query.with(pageable);
        List<Doctor> doctors = mongoTemplate.find(query, Doctor.class);
        
        return new PageImpl<>(doctors, pageable, total);
    }

    // ── DTOs ──────────────────────────────────────────────────────────────────

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class PatientStats {
        private long totalAppointments;
        private long completedAppointments;
        private long upcomingAppointments;
        private long cancelledAppointments;
        private double totalSpent;
        private long activePrescriptions;
        private long activeAllergies;
    }
}
