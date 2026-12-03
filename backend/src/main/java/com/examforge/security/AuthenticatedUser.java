package com.examforge.security;

import com.examforge.user.Role;

/** Authenticated principal bound into security context and injected via {@link CurrentUser}. */
public record AuthenticatedUser(Long id, String email, Role role) {}
