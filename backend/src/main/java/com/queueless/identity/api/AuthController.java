package com.queueless.identity.api;

import com.queueless.common.security.CurrentUser;
import com.queueless.common.security.JwtService;
import com.queueless.identity.api.IdentityDtos.AuthResponse;
import com.queueless.identity.api.IdentityDtos.LoginRequest;
import com.queueless.identity.api.IdentityDtos.MeResponse;
import com.queueless.identity.api.IdentityDtos.RegisterRequest;
import com.queueless.identity.api.IdentityDtos.StaffAssignmentView;
import com.queueless.identity.service.IdentityService;
import com.queueless.identity.service.IdentityServiceImpl;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class AuthController {

    private final IdentityServiceImpl identityServiceImpl;
    private final IdentityService identityService;
    private final JwtService jwtService;
    private final CurrentUser currentUser;

    public AuthController(
            IdentityServiceImpl identityServiceImpl,
            IdentityService identityService,
            JwtService jwtService,
            CurrentUser currentUser) {
        this.identityServiceImpl = identityServiceImpl;
        this.identityService = identityService;
        this.jwtService = jwtService;
        this.currentUser = currentUser;
    }

    @PostMapping("/auth/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        IdentityService.UserSummary user = identityServiceImpl.registerVisitor(
                request.email(), request.password(), request.displayName());
        JwtService.IssuedToken token = jwtService.issueToken(user.id());
        MeResponse me = buildMe(user);
        return ResponseEntity.status(HttpStatus.CREATED).body(new AuthResponse(token.token(), token.expiresAt(), me));
    }

    @PostMapping("/auth/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        IdentityService.UserSummary user = identityServiceImpl.authenticate(request.email(), request.password());
        JwtService.IssuedToken token = jwtService.issueToken(user.id());
        MeResponse me = buildMe(user);
        return ResponseEntity.ok(new AuthResponse(token.token(), token.expiresAt(), me));
    }

    @GetMapping("/me")
    public MeResponse me() {
        UUID userId = currentUser.requireUserId();
        return buildMe(identityService.getUser(userId));
    }

    private MeResponse buildMe(IdentityService.UserSummary user) {
        List<StaffAssignmentView> assignments = identityService.getAssignmentsForUser(user.id()).stream()
                .map(a -> new StaffAssignmentView(a.id(), a.userId(), a.organizationId(), a.departmentId(), a.role()))
                .toList();
        return new MeResponse(user.id(), user.email(), user.displayName(), assignments);
    }
}
