package com.smartcare.service;

import com.smartcare.model.Doctor;
import com.smartcare.model.Patient;
import com.smartcare.model.PasswordReset;
import com.smartcare.model.User;
import com.smartcare.repository.DoctorRepository;
import com.smartcare.repository.PatientRepository;
import com.smartcare.repository.PasswordResetRepository;
import com.smartcare.repository.UserRepository;
import com.smartcare.security.JwtTokenProvider;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final EmailService emailService;
    private final PasswordResetRepository passwordResetRepository;
    
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int OTP_EXPIRY_MINUTES = 10;
    private static final int MAX_OTP_ATTEMPTS = 3;

    @Data
    public static class AuthResponse {
        private String token;
        private String userId;
        private String email;
        private String fullName;
        private String role;
        private String patientId;
        private String doctorId;
    }

    // ── Patient Registration ──────────────────────────────────────────────────

    public AuthResponse registerPatient(String email, String rawPassword, String fullName, String phone, String gender, String dob) {
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("Email address already registered");
        }

        User user = User.builder()
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .fullName(fullName)
                .role("ROLE_PATIENT")
                .phoneNumber(phone)
                .active(true)
                .build();
        User savedUser = userRepository.save(user);

        Patient patient = Patient.builder()
                .userId(savedUser.getId())
                .fullName(fullName)
                .email(email)
                .phoneNumber(phone)
                .dob(dob) // Remove default - make required
                .gender(gender) // Remove default - make required
                .bloodGroup(null) // Remove default - make required
                .emergencyContact(phone)
                .medicalNotes("New SmartCare Patient")
                .build();
        Patient savedPatient = patientRepository.save(patient);

        String token = tokenProvider.generateToken(savedUser.getId(), savedUser.getEmail(), savedUser.getRole(), savedUser.getFullName(), savedPatient.getId(), null);

        AuthResponse res = new AuthResponse();
        res.setToken(token);
        res.setUserId(savedUser.getId());
        res.setEmail(savedUser.getEmail());
        res.setFullName(savedUser.getFullName());
        res.setRole(savedUser.getRole());
        res.setPatientId(savedPatient.getId());
        return res;
    }

    // ── Doctor Registration ───────────────────────────────────────────────────

    public AuthResponse registerDoctor(String email, String rawPassword, String fullName, String phone,
                                       String specialization, String departmentId, String departmentName,
                                       String branchId, String branchName, String roomNumber) {
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("Email address already registered");
        }

        User user = User.builder()
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .fullName(fullName)
                .role("ROLE_DOCTOR")
                .phoneNumber(phone)
                .active(true)
                .build();
        User savedUser = userRepository.save(user);

        Doctor doctor = Doctor.builder()
                .userId(savedUser.getId())
                .doctorName(fullName)
                .specialization(specialization)
                .departmentId(departmentId)
                .departmentName(departmentName)
                .branchId(branchId)
                .branchName(branchName)
                .roomNumber(roomNumber)
                .avgConsultationMinutes(15)
                .active(true)
                .build();
        Doctor savedDoctor = doctorRepository.save(doctor);

        String token = tokenProvider.generateToken(savedUser.getId(), savedUser.getEmail(), savedUser.getRole(), savedUser.getFullName(), null, savedDoctor.getId());

        AuthResponse res = new AuthResponse();
        res.setToken(token);
        res.setUserId(savedUser.getId());
        res.setEmail(savedUser.getEmail());
        res.setFullName(savedUser.getFullName());
        res.setRole(savedUser.getRole());
        res.setDoctorId(savedDoctor.getId());
        return res;
    }

    // ── Admin Registration ────────────────────────────────────────────────────

    public AuthResponse registerAdmin(String email, String rawPassword, String fullName, String phone) {
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("Email address already registered");
        }

        User user = User.builder()
                .email(email)
                .password(passwordEncoder.encode(rawPassword))
                .fullName(fullName)
                .role("ROLE_ADMIN")
                .phoneNumber(phone)
                .active(true)
                .build();
        User savedUser = userRepository.save(user);

        String token = tokenProvider.generateToken(savedUser.getId(), savedUser.getEmail(), savedUser.getRole(), savedUser.getFullName(), null, null);

        AuthResponse res = new AuthResponse();
        res.setToken(token);
        res.setUserId(savedUser.getId());
        res.setEmail(savedUser.getEmail());
        res.setFullName(savedUser.getFullName());
        res.setRole(savedUser.getRole());
        return res;
    }

    // ── Login ─────────────────────────────────────────────────────────────────

    public AuthResponse login(String email, String rawPassword) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Invalid email or password"));

        if (!passwordEncoder.matches(rawPassword, user.getPassword())) {
            throw new IllegalArgumentException("Invalid email or password");
        }

        // Fetch patientId or doctorId based on role
String patientId = null;
String doctorId = null;

if ("ROLE_PATIENT".equals(user.getRole())) {
    var patient = patientRepository.findByUserId(user.getId());
    if (patient.isPresent()) {
        patientId = patient.get().getId();
    }
} else if ("ROLE_DOCTOR".equals(user.getRole())) {
    var doctor = doctorRepository.findByUserId(user.getId());
    if (doctor.isPresent()) {
        doctorId = doctor.get().getId();
    }
}

        String token = tokenProvider.generateToken(user.getId(), user.getEmail(), user.getRole(), user.getFullName(), patientId, doctorId);

        AuthResponse res = new AuthResponse();
        res.setToken(token);
        res.setUserId(user.getId());
        res.setEmail(user.getEmail());
        res.setFullName(user.getFullName());
        res.setRole(user.getRole());
        res.setPatientId(patientId);
        res.setDoctorId(doctorId);

        return res;
    }

    // ── FCM Token Update ──────────────────────────────────────────────────────

    public void updateFcmToken(String userId, String fcmToken) {
        userRepository.findById(userId).ifPresent(user -> {
            user.setFcmToken(fcmToken);
            userRepository.save(user);
        });
    }

    // ── Password Reset OTP ────────────────────────────────────────────────────

    public String generatePasswordResetOtp(String email) {
        // Check if user exists (but don't reveal this to prevent enumeration)
        boolean userExists = userRepository.existsByEmail(email);
        if (!userExists) {
            // Still return success to prevent email enumeration
            log.warn("Password reset requested for non-existent email: {}", email);
            return "000000"; // Fake OTP
        }
        
        // Delete any existing unused OTPs for this email
        passwordResetRepository.deleteByEmail(email);
        
        // Generate secure 6-digit OTP
        String otp = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        
        // Store OTP in database with expiry
        Instant expiresAt = Instant.now().plus(OTP_EXPIRY_MINUTES, TimeUnit.MINUTES.toChronoUnit());
        
        PasswordReset passwordReset = PasswordReset.builder()
                .email(email)
                .otp(passwordEncoder.encode(otp)) // Hash the OTP
                .expiresAt(expiresAt)
                .attempts(0)
                .maxAttempts(MAX_OTP_ATTEMPTS)
                .used(false)
                .build();
        
        passwordResetRepository.save(passwordReset);
        
        // Send OTP via email
        try {
            emailService.sendOtpEmail(email, otp);
            log.info("OTP sent successfully to email: {}", email);
        } catch (Exception e) {
            log.error("Failed to send OTP email: {}", e.getMessage());
            // In production, you might want to handle this differently
            // For now, we'll still return success to prevent enumeration
        }
        
        // Return success message (not the OTP)
        return "OTP_SENT";
    }

    public boolean verifyOtp(String email, String otp) {
        Optional<PasswordReset> resetOpt = passwordResetRepository.findByEmailAndUsedFalse(email);
        
        if (resetOpt.isEmpty()) {
            return false;
        }
        
        PasswordReset reset = resetOpt.get();
        
        // Check if expired
        if (Instant.now().isAfter(reset.getExpiresAt())) {
            passwordResetRepository.delete(reset);
            return false;
        }
        
        // Check attempt limit
        if (reset.getAttempts() >= reset.getMaxAttempts()) {
            passwordResetRepository.delete(reset);
            return false;
        }
        
        // Verify OTP
        boolean isValid = passwordEncoder.matches(otp, reset.getOtp());
        
        if (!isValid) {
            // Increment attempts
            reset.setAttempts(reset.getAttempts() + 1);
            passwordResetRepository.save(reset);
            return false;
        }
        
        return true;
    }

    public void resetPassword(String email, String otp, String newPassword) {
        Optional<PasswordReset> resetOpt = passwordResetRepository.findByEmailAndUsedFalse(email);
        
        if (resetOpt.isEmpty()) {
            throw new IllegalArgumentException("Invalid or expired OTP");
        }
        
        PasswordReset reset = resetOpt.get();
        
        // Check if expired
        if (Instant.now().isAfter(reset.getExpiresAt())) {
            passwordResetRepository.delete(reset);
            throw new IllegalArgumentException("Invalid or expired OTP");
        }
        
        // Check attempt limit
        if (reset.getAttempts() >= reset.getMaxAttempts()) {
            passwordResetRepository.delete(reset);
            throw new IllegalArgumentException("Too many failed attempts. Please request a new OTP.");
        }
        
        // Verify OTP
        if (!passwordEncoder.matches(otp, reset.getOtp())) {
            reset.setAttempts(reset.getAttempts() + 1);
            passwordResetRepository.save(reset);
            throw new IllegalArgumentException("Invalid OTP");
        }
        
        // Check if already used
        if (reset.isUsed()) {
            passwordResetRepository.delete(reset);
            throw new IllegalArgumentException("OTP already used");
        }
        
        // Reset password
        userRepository.findByEmail(email).ifPresent(user -> {
            user.setPassword(passwordEncoder.encode(newPassword));
            userRepository.save(user);
        });
        
        // Mark OTP as used
        reset.setUsed(true);
        passwordResetRepository.save(reset);
        
        // Delete after marking as used (optional - keep for audit trail)
        passwordResetRepository.delete(reset);
    }
}
