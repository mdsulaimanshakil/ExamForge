package com.examforge.user.admin;

import com.examforge.common.web.PageResponse;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.user.Role;
import com.examforge.user.UserStatus;
import com.examforge.user.admin.AdminUserDtos.AdminUserSummary;
import com.examforge.user.admin.AdminUserDtos.CreateUserRequest;
import com.examforge.user.admin.AdminUserDtos.ResetPasswordRequest;
import com.examforge.user.admin.AdminUserDtos.UpdateRoleRequest;
import com.examforge.user.admin.AdminUserDtos.UpdateStatusRequest;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST API for admin user listing, creation, role/status updates, and password reset. */
@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<AdminUserSummary>> list(
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) String q,
            Pageable pageable) {
        return ResponseEntity.ok(adminUserService.listUsers(role, status, q, pageable));
    }

    @PostMapping
    public ResponseEntity<AdminUserSummary> create(
            @Valid @RequestBody CreateUserRequest request, @CurrentUser AuthenticatedUser actor) {
        AdminUserSummary created = adminUserService.createUser(request, actor.id());
        return ResponseEntity.created(URI.create("/api/v1/admin/users/" + created.id()))
                .body(created);
    }

    @PatchMapping("/{id}/role")
    public ResponseEntity<AdminUserSummary> updateRole(
            @PathVariable Long id,
            @Valid @RequestBody UpdateRoleRequest request,
            @CurrentUser AuthenticatedUser actor) {
        return ResponseEntity.ok(adminUserService.updateUserRole(id, request.role(), actor.id()));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<AdminUserSummary> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateStatusRequest request,
            @CurrentUser AuthenticatedUser actor) {
        return ResponseEntity.ok(adminUserService.updateUserStatus(id, request.status(), actor.id()));
    }

    @PostMapping("/{id}/reset-password")
    public ResponseEntity<Void> resetPassword(
            @PathVariable Long id,
            @Valid @RequestBody ResetPasswordRequest request,
            @CurrentUser AuthenticatedUser actor) {
        adminUserService.resetPassword(id, request.resolvedPassword(), actor.id());
        return ResponseEntity.noContent().build();
    }
}
