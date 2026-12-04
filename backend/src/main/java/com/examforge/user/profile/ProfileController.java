package com.examforge.user.profile;

import com.examforge.auth.AuthCookieService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import com.examforge.user.profile.ProfileDtos.ChangePasswordRequest;
import com.examforge.user.profile.ProfileDtos.ProfileResponse;
import com.examforge.user.profile.ProfileDtos.UpdateProfileRequest;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST API for authenticated user profile management and password changes. */
@RestController
@RequestMapping("/api/v1/profile")
@PreAuthorize("isAuthenticated()")
public class ProfileController {

    private final ProfileService profileService;
    private final AuthCookieService authCookieService;

    public ProfileController(ProfileService profileService, AuthCookieService authCookieService) {
        this.profileService = profileService;
        this.authCookieService = authCookieService;
    }

    @GetMapping
    public ResponseEntity<ProfileResponse> getProfile(@CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(profileService.getProfile(user.id()));
    }

    @PatchMapping
    public ResponseEntity<ProfileResponse> updateProfile(
            @Valid @RequestBody UpdateProfileRequest request, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(profileService.updateProfile(user.id(), request));
    }

    @PutMapping
    public ResponseEntity<ProfileResponse> replaceProfile(
            @Valid @RequestBody UpdateProfileRequest request, @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(profileService.updateProfile(user.id(), request));
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @CurrentUser AuthenticatedUser user,
            HttpServletRequest httpRequest) {
        String rawRefresh = extractRefreshCookie(httpRequest);
        profileService.changePassword(
                user.id(), request.currentPassword(), request.newPassword(), rawRefresh);
        return ResponseEntity.noContent().build();
    }

    private String extractRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String cookieName = authCookieService.refreshCookieName();
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}

