package com.queueless.identity.service;

import com.queueless.common.error.ApiException;
import com.queueless.identity.domain.Department;
import com.queueless.identity.domain.Organization;
import com.queueless.identity.domain.StaffAssignment;
import com.queueless.identity.domain.StaffRole;
import com.queueless.identity.domain.User;
import com.queueless.identity.repo.DepartmentRepository;
import com.queueless.identity.repo.OrganizationRepository;
import com.queueless.identity.repo.StaffAssignmentRepository;
import com.queueless.identity.repo.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class IdentityServiceImpl implements IdentityService {

    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final StaffAssignmentRepository staffAssignmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final LoginThrottle loginThrottle;
    private final Clock clock;

    public IdentityServiceImpl(
            OrganizationRepository organizationRepository,
            DepartmentRepository departmentRepository,
            UserRepository userRepository,
            StaffAssignmentRepository staffAssignmentRepository,
            PasswordEncoder passwordEncoder,
            LoginThrottle loginThrottle,
            Clock clock) {
        this.organizationRepository = organizationRepository;
        this.departmentRepository = departmentRepository;
        this.userRepository = userRepository;
        this.staffAssignmentRepository = staffAssignmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.loginThrottle = loginThrottle;
        this.clock = clock;
    }

    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public UserSummary registerVisitor(String email, String rawPassword, String displayName) {
        // BCrypt reads at most 72 bytes, and Spring's encoder rejects anything longer.
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("PASSWORD_TOO_LONG", "Use a password of at most 72 characters (fewer with accents or emoji).");
        }
        String normalized = normalizeEmail(email);
        if (userRepository.existsByEmailNormalized(normalized)) {
            throw ApiException.conflict("EMAIL_EXISTS", "An account with this email already exists.");
        }
        User user = new User(
                UUID.randomUUID(),
                normalized,
                passwordEncoder.encode(rawPassword),
                displayName.trim(),
                clock.instant());
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.conflict("EMAIL_EXISTS", "An account with this email already exists.");
        }
        return toSummary(user);
    }

    @Transactional(readOnly = true)
    public UserSummary authenticate(String email, String rawPassword) {
        String normalized = normalizeEmail(email);
        loginThrottle.check(normalized);
        User user = userRepository.findByEmailNormalized(normalized).orElse(null);
        if (user == null || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            loginThrottle.recordFailure(normalized);
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "Invalid email or password.");
        }
        loginThrottle.clear(normalized);
        return toSummary(user);
    }

    @Transactional
    public DepartmentSummary createDepartment(UUID actorId, UUID organizationId, String name) {
        UUID orgId = organizationId != null ? organizationId : getPrimaryOrganization().id();
        if (!isAdmin(actorId, orgId)) {
            throw ApiException.forbidden("FORBIDDEN", "Only an organization administrator can create departments.");
        }
        organizationRepository.findById(orgId)
                .orElseThrow(() -> ApiException.notFound("ORGANIZATION_NOT_FOUND", "Organization not found."));
        Department dept = new Department(UUID.randomUUID(), orgId, name.trim(), clock.instant());
        departmentRepository.save(dept);
        return toSummary(dept);
    }

    @Transactional
    public StaffAssignmentSummary assignStaff(UUID actorId, UUID userId, UUID organizationId, UUID departmentId, StaffRole role) {
        UUID orgId = organizationId != null ? organizationId : getPrimaryOrganization().id();
        if (!isAdmin(actorId, orgId)) {
            throw ApiException.forbidden("FORBIDDEN", "Only an organization administrator can assign staff.");
        }
        if (!userRepository.existsById(userId)) {
            throw ApiException.notFound("USER_NOT_FOUND", "User not found.");
        }
        if (role == StaffRole.OPERATOR) {
            if (departmentId == null) {
                throw ApiException.badRequest("DEPARTMENT_REQUIRED", "Operators must be assigned to a department.");
            }
            Department dept = departmentRepository.findById(departmentId)
                    .orElseThrow(() -> ApiException.notFound("DEPARTMENT_NOT_FOUND", "Department not found."));
            if (!dept.getOrganizationId().equals(orgId)) {
                throw ApiException.badRequest("DEPARTMENT_ORG_MISMATCH", "Department does not belong to the organization.");
            }
        }
        boolean exists = role == StaffRole.ADMIN
                ? isAdmin(userId, orgId)
                : isOperatorForDepartment(userId, departmentId);
        if (exists) {
            throw ApiException.conflict("ASSIGNMENT_EXISTS", "This person already has that role.");
        }
        StaffAssignment assignment = new StaffAssignment(
                UUID.randomUUID(),
                userId,
                orgId,
                role == StaffRole.ADMIN ? null : departmentId,
                role,
                clock.instant());
        staffAssignmentRepository.save(assignment);
        return toSummary(assignment);
    }

    /** Access ends at once: every command re-reads assignments from the database. */
    @Transactional
    public void removeAssignment(UUID actorId, UUID assignmentId) {
        StaffAssignment assignment = staffAssignmentRepository.findById(assignmentId)
                .orElseThrow(() -> ApiException.notFound("ASSIGNMENT_NOT_FOUND", "Staff assignment not found."));
        if (!isAdmin(actorId, assignment.getOrganizationId())) {
            throw ApiException.forbidden("FORBIDDEN", "Only an organization administrator can remove staff.");
        }
        if (assignment.getRole() == StaffRole.ADMIN && assignment.getUserId().equals(actorId)) {
            throw ApiException.conflict("CANNOT_REMOVE_SELF", "You cannot remove your own administrator role.");
        }
        staffAssignmentRepository.delete(assignment);
    }

    @Transactional(readOnly = true)
    public List<StaffAssignmentSummary> listAllAssignments(UUID actorId) {
        requireAnyAdmin(actorId);
        OrganizationSummary org = getPrimaryOrganization();
        return staffAssignmentRepository.findByOrganizationId(org.id()).stream()
                .map(this::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UserSummary> listUsers(UUID actorId) {
        requireAnyAdmin(actorId);
        return userRepository.findAll().stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public UserSummary getUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found."));
        return toSummary(user);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> findUserByEmail(String email) {
        return userRepository.findByEmailNormalized(normalizeEmail(email)).map(this::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public DepartmentSummary getDepartment(UUID departmentId) {
        Department dept = departmentRepository.findById(departmentId)
                .orElseThrow(() -> ApiException.notFound("DEPARTMENT_NOT_FOUND", "Department not found."));
        return toSummary(dept);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepartmentSummary> listDepartments() {
        return departmentRepository.findAll().stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<StaffAssignmentSummary> getAssignmentsForUser(UUID userId) {
        return staffAssignmentRepository.findByUserId(userId).stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isAdmin(UUID userId, UUID organizationId) {
        return staffAssignmentRepository.existsByUserIdAndRoleAndOrganizationId(userId, StaffRole.ADMIN, organizationId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isAnyAdmin(UUID userId) {
        return staffAssignmentRepository.findByUserId(userId).stream()
                .anyMatch(a -> a.getRole() == StaffRole.ADMIN);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isOperatorForDepartment(UUID userId, UUID departmentId) {
        return staffAssignmentRepository.existsByUserIdAndRoleAndDepartmentId(userId, StaffRole.OPERATOR, departmentId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isStaffForDepartment(UUID userId, UUID departmentId) {
        Department dept = departmentRepository.findById(departmentId)
                .orElseThrow(() -> ApiException.notFound("DEPARTMENT_NOT_FOUND", "Department not found."));
        return isAdmin(userId, dept.getOrganizationId()) || isOperatorForDepartment(userId, departmentId);
    }

    @Override
    @Transactional(readOnly = true)
    public void requireAnyAdmin(UUID userId) {
        if (!isAnyAdmin(userId)) {
            throw ApiException.forbidden("FORBIDDEN", "Administrator role required.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void requireAdminForDepartment(UUID userId, UUID departmentId) {
        Department dept = departmentRepository.findById(departmentId)
                .orElseThrow(() -> ApiException.notFound("DEPARTMENT_NOT_FOUND", "Department not found."));
        if (!isAdmin(userId, dept.getOrganizationId())) {
            throw ApiException.forbidden("FORBIDDEN", "Administrator role required for this department.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void requireStaffForDepartment(UUID userId, UUID departmentId) {
        if (!isStaffForDepartment(userId, departmentId)) {
            throw ApiException.forbidden("FORBIDDEN", "Staff access required for this department.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizationSummary getPrimaryOrganization() {
        Organization org = organizationRepository.findAll().stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("ORGANIZATION_NOT_FOUND", "No organization configured."));
        return new OrganizationSummary(org.getId(), org.getName());
    }

    @Override
    @Transactional
    public DepartmentSummary getOrCreateDefaultDepartment(UUID organizationId, String name) {
        return departmentRepository.findByOrganizationIdOrderByNameAsc(organizationId).stream()
                .filter(d -> d.getName().equalsIgnoreCase(name))
                .findFirst()
                .map(this::toSummary)
                .orElseGet(() -> {
                    Department dept = new Department(UUID.randomUUID(), organizationId, name, clock.instant());
                    departmentRepository.save(dept);
                    return toSummary(dept);
                });
    }

    private UserSummary toSummary(User u) {
        return new UserSummary(u.getId(), u.getEmailNormalized(), u.getDisplayName());
    }

    private DepartmentSummary toSummary(Department d) {
        return new DepartmentSummary(d.getId(), d.getOrganizationId(), d.getName());
    }

    private StaffAssignmentSummary toSummary(StaffAssignment a) {
        return new StaffAssignmentSummary(a.getId(), a.getUserId(), a.getOrganizationId(), a.getDepartmentId(), a.getRole());
    }
}
