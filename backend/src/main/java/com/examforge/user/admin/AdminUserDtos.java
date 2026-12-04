package com.examforge.user.admin;

import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Co-located request and response records for admin user management. */
public final class AdminUserDtos {

    private AdminUserDtos() {}

    public record AdminUserSummary(
            Long id,
            String email,
            String fullName,
            Role role,
            UserStatus status,
            String studentCode,
            String department,
            Instant lastLoginAt,
            Instant createdAt,
            long version) {

        public static AdminUserSummary from(User user) {
            return new AdminUserSummary(
                    user.getId(),
                    user.getEmail(),
                    user.getFullName(),
                    user.getRole(),
                    user.getStatus(),
                    user.getStudentCode(),
                    user.getDepartment(),
                    user.getLastLoginAt(),
                    user.getCreatedAt(),
                    user.getVersion());
        }
    }

    public record CreateUserRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 120) String fullName,
            @NotNull Role role,
            @Size(min = 8, max = 100) String password,
            @Size(min = 8, max = 100) String temporaryPassword,
            @Size(max = 40) String studentCode,
            @Size(max = 120) String department) {

        public String resolvedPassword() {
            return password != null && !password.isBlank() ? password : temporaryPassword;
        }
    }

    public record UpdateRoleRequest(@NotNull Role role) {}

    public record UpdateStatusRequest(@NotNull UserStatus status) {}

    public record ResetPasswordRequest(
            @Size(min = 8, max = 100) String temporaryPassword,
            @Size(min = 8, max = 100) String newPassword) {

        public String resolvedPassword() {
            if (temporaryPassword != null && !temporaryPassword.isBlank()) {
                return temporaryPassword;
            }
            return newPassword;
        }
    }
}

