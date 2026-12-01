package com.blvalidator.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;
    private final CurrentUser currentUser;

    public AuthController(AuthService auth, CurrentUser currentUser) {
        this.auth = auth;
        this.currentUser = currentUser;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthSession register(@RequestBody RegisterRequest request, HttpServletRequest http) {
        return auth.register(request.companyName(), request.email(), request.password(), http.getRemoteAddr());
    }

    @PostMapping("/login")
    public AuthSession login(@RequestBody LoginRequest request, HttpServletRequest http) {
        return auth.login(request.email(), request.password(), http.getRemoteAddr());
    }

    @GetMapping("/me")
    public AccountInfo me() {
        return auth.me(currentUser.userId());
    }

    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutEverywhere() {
        auth.logoutEverywhere(currentUser.userId());
    }

    @PostMapping("/password-recovery")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void requestPasswordReset(@RequestBody PasswordRecoveryRequest request, HttpServletRequest http) {
        auth.requestPasswordReset(request.email(), http.getRemoteAddr());
    }

    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@RequestBody PasswordResetRequest request) {
        auth.resetPassword(request.token(), request.password());
    }

    public record RegisterRequest(String companyName, String email, String password) {
    }

    public record LoginRequest(String email, String password) {
    }

    public record PasswordRecoveryRequest(String email) {
    }

    public record PasswordResetRequest(String token, String password) {
    }
}
