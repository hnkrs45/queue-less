package com.queueless.identity.service;

import com.queueless.identity.domain.Department;
import com.queueless.identity.domain.Organization;
import com.queueless.identity.domain.StaffAssignment;
import com.queueless.identity.domain.StaffRole;
import com.queueless.identity.domain.User;
import com.queueless.identity.repo.DepartmentRepository;
import com.queueless.identity.repo.OrganizationRepository;
import com.queueless.identity.repo.StaffAssignmentRepository;
import com.queueless.identity.repo.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Component
@Order(1)
public class PilotIdentitySeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PilotIdentitySeeder.class);

    public static final UUID PILOT_ORG_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID PILOT_DEPT_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final StaffAssignmentRepository staffAssignmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String adminEmail;
    private final String adminPassword;
    private final String adminDisplayName;
    private final boolean seedPilot;

    public PilotIdentitySeeder(
            OrganizationRepository organizationRepository,
            DepartmentRepository departmentRepository,
            UserRepository userRepository,
            StaffAssignmentRepository staffAssignmentRepository,
            PasswordEncoder passwordEncoder,
            Clock clock,
            @Value("${app.seed-admin.email:}") String adminEmail,
            @Value("${app.seed-admin.password:}") String adminPassword,
            @Value("${app.seed-admin.display-name:Campus Administrator}") String adminDisplayName,
            @Value("${app.seed-pilot.enabled:true}") boolean seedPilot) {
        this.organizationRepository = organizationRepository;
        this.departmentRepository = departmentRepository;
        this.userRepository = userRepository;
        this.staffAssignmentRepository = staffAssignmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.adminDisplayName = adminDisplayName;
        this.seedPilot = seedPilot;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Organization org = organizationRepository.findAll().stream().findFirst().orElse(null);
        if (org == null && seedPilot) {
            org = new Organization(PILOT_ORG_ID, "Campus Service Desk Pilot", clock.instant());
            organizationRepository.save(org);
            Department dept = new Department(PILOT_DEPT_ID, org.getId(), "Examination Department", clock.instant());
            departmentRepository.save(dept);
            log.info("Seeded pilot organization and Examination Department.");
        }

        if (org != null && !staffAssignmentRepository.existsByRole(StaffRole.ADMIN)) {
            if (!adminEmail.isBlank() && !adminPassword.isBlank()) {
                String normalized = IdentityServiceImpl.normalizeEmail(adminEmail);
                User admin = userRepository.findByEmailNormalized(normalized).orElseGet(() -> {
                    User u = new User(
                            UUID.randomUUID(),
                            normalized,
                            passwordEncoder.encode(adminPassword),
                            adminDisplayName.trim(),
                            clock.instant());
                    return userRepository.save(u);
                });
                staffAssignmentRepository.save(new StaffAssignment(
                        UUID.randomUUID(),
                        admin.getId(),
                        org.getId(),
                        null,
                        StaffRole.ADMIN,
                        clock.instant()));
                log.info("Seeded initial administrator account.");
            } else {
                log.warn("No ADMIN exists and SEED_ADMIN_EMAIL / SEED_ADMIN_PASSWORD are not set.");
            }
        }
    }
}
