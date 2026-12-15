package com.smartcare.config;

import com.smartcare.model.Appointment;
import com.smartcare.repository.AppointmentRepository;
import com.smartcare.repository.QueueStateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One-time migration that:
 * 1. Collapses the old 14 live statuses down to 8 canonical ones.
 * 2. Clears the stale `queues` collection so it is rebuilt correctly on first access.
 *
 * Self-disables after first run via a document in the `migration_flags` collection.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataMigration implements ApplicationRunner {

    private final AppointmentRepository appointmentRepository;
    private final QueueStateRepository queueStateRepository;
    private final MongoTemplate mongoTemplate;

    private static final String MIGRATION_NAME = "status_v2";

    /** Maps every legacy status to its canonical replacement. */
    private static final Map<String, String> STATUS_MAP = Map.of(
            "WAITING_FOR_SCHEDULING", "PENDING_PAYMENT",
            "WAITING",                "CONFIRMED",
            "APPROACHING",            "CONFIRMED",
            "BOOKED",                 "CONFIRMED",
            "IN_QUEUE",               "CONFIRMED",
            "NOW_SERVING",            "IN_PROGRESS",
            "RESCHEDULED",            "CONFIRMED"
    );

    @Override
    public void run(ApplicationArguments args) {
        if (alreadyRan()) {
            log.info("Data migration '{}' already completed — skipping.", MIGRATION_NAME);
            return;
        }

        log.info("=== Starting one-time data migration '{}' ===", MIGRATION_NAME);

        // 1. Migrate appointment statuses
        List<Appointment> all = appointmentRepository.findAll();
        int migrated = 0;
        for (Appointment apt : all) {
            String newStatus = STATUS_MAP.get(apt.getStatus());
            if (newStatus != null) {
                apt.setStatus(newStatus);
                appointmentRepository.save(apt);
                migrated++;
            }
        }
        log.info("Migrated {} appointment(s) to canonical statuses.", migrated);

        // 2. Clear stale queue cache — will be rebuilt on next queue GET
        long queuesDeleted = queueStateRepository.count();
        queueStateRepository.deleteAll();
        log.info("Cleared {} stale queue document(s).", queuesDeleted);

        // 3. Mark migration as done
        markDone();
        log.info("=== Data migration '{}' completed successfully ===", MIGRATION_NAME);
    }

    private boolean alreadyRan() {
        try {
            if (!mongoTemplate.collectionExists("migration_flags")) return false;
            return mongoTemplate.getCollection("migration_flags")
                    .find(new Document("name", MIGRATION_NAME))
                    .first() != null;
        } catch (Exception e) {
            log.warn("Could not check migration_flags: {}", e.getMessage());
            return false;
        }
    }

    private void markDone() {
        mongoTemplate.getCollection("migration_flags")
                .insertOne(new Document("name", MIGRATION_NAME)
                        .append("ranAt", Instant.now().toString()));
    }
}
