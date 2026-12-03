package com.examforge.auth.dto;

import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserStatus;
import java.time.Instant;

public record UserResponse(
        Long id,
        String email,
        String fullName,
        Role role,
        UserStatus status,
        String studentCode,
        String department,
        Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getStatus(),
                user.getStudentCode(),
                user.getDepartment(),
                user.getCreatedAt());
    }
}
