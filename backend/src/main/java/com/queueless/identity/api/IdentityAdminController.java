package com.queueless.identity.api;

import com.queueless.common.security.CurrentUser;
import com.queueless.identity.api.IdentityDtos.CreateDepartmentRequest;
import com.queueless.identity.api.IdentityDtos.CreateStaffAssignmentRequest;
import com.queueless.identity.api.IdentityDtos.DepartmentResponse;
import com.queueless.identity.api.IdentityDtos.StaffAssignmentView;
import com.queueless.identity.api.IdentityDtos.UserView;
import com.queueless.identity.service.IdentityService;
import com.queueless.identity.service.IdentityServiceImpl;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class IdentityAdminController {

    private final IdentityServiceImpl identityServiceImpl;
    private final IdentityService identityService;
    private final CurrentUser currentUser;

    public IdentityAdminController(
            IdentityServiceImpl identityServiceImpl,
            IdentityService identityService,
            CurrentUser currentUser) {
        this.identityServiceImpl = identityServiceImpl;
        this.identityService = identityService;
        this.currentUser = currentUser;
    }

    @GetMapping("/departments")
    public List<DepartmentResponse> listDepartments() {
        return identityService.listDepartments().stream()
                .map(d -> new DepartmentResponse(d.id(), d.organizationId(), d.name()))
                .toList();
    }

    @PostMapping("/departments")
    public ResponseEntity<DepartmentResponse> createDepartment(@Valid @RequestBody CreateDepartmentRequest request) {
        UUID actorId = currentUser.requireUserId();
        IdentityService.DepartmentSummary dept = identityServiceImpl.createDepartment(
                actorId, request.organizationId(), request.name());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new DepartmentResponse(dept.id(), dept.organizationId(), dept.name()));
    }

    @GetMapping("/staff-assignments")
    public List<StaffAssignmentView> listStaffAssignments() {
        UUID actorId = currentUser.requireUserId();
        return identityServiceImpl.listAllAssignments(actorId).stream()
                .map(a -> new StaffAssignmentView(a.id(), a.userId(), a.organizationId(), a.departmentId(), a.role()))
                .toList();
    }

    @PostMapping("/staff-assignments")
    public ResponseEntity<StaffAssignmentView> createStaffAssignment(
            @Valid @RequestBody CreateStaffAssignmentRequest request) {
        UUID actorId = currentUser.requireUserId();
        IdentityService.StaffAssignmentSummary a = identityServiceImpl.assignStaff(
                actorId, request.userId(), request.organizationId(), request.departmentId(), request.role());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new StaffAssignmentView(a.id(), a.userId(), a.organizationId(), a.departmentId(), a.role()));
    }

    @DeleteMapping("/staff-assignments/{id}")
    public ResponseEntity<Void> removeStaffAssignment(@PathVariable UUID id) {
        identityServiceImpl.removeAssignment(currentUser.requireUserId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users")
    public List<UserView> listUsers() {
        UUID actorId = currentUser.requireUserId();
        return identityServiceImpl.listUsers(actorId).stream()
                .map(u -> new UserView(u.id(), u.email(), u.displayName()))
                .toList();
    }
}
