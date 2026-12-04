package com.examforge.user.profile;

import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Co-located request and response records for user self-service profile operations. */
public final class ProfileDtos {

    private ProfileDtos() {}

    public record ProfileResponse(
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

        public static ProfileResponse from(User user) {
            return new ProfileResponse(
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

    public record UpdateProfileRequest(
            @NotBlank @Size(max = 120) String fullName,
            @Size(max = 40) String studentCode,
            @Size(max = 120) String department) {}

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 100) String newPassword) {}
}

