package com.examforge.auth.dto;

/** Internal service return carrying both tokens so REST and Thymeleaf controllers can set cookies. */
public record LoginResult(String accessToken, String rawRefreshToken, long expiresIn, UserResponse user) {}
