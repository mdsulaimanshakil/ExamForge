package com.examforge.security;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Exposes {@code currentUser} ({@link AuthenticatedUser} or {@code null}) to all Thymeleaf views. */
@ControllerAdvice(basePackages = "com.examforge.web")
public class CurrentUserModelAdvice {

    @ModelAttribute("currentUser")
    public AuthenticatedUser currentUser() {
        return CurrentUserArgumentResolver.resolveFromSecurityContext();
    }
}
