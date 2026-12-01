package com.blvalidator.auth;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {
    private final UserService users;
    private final CurrentUser currentUser;

    public UserController(UserService users, CurrentUser currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<UserResponse> list() {
        return users.list(currentUser.clientId()).stream().map(UserResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse invite(@RequestBody InviteRequest request) {
        return UserResponse.from(users.invite(currentUser.clientId(), request.email(), request.role()));
    }

    @PutMapping("/{userId}/status")
    public UserResponse setStatus(@PathVariable UUID userId, @RequestBody StatusRequest request) {
        return UserResponse.from(users.setEnabled(currentUser.clientId(), currentUser.userId(), userId,
                request.enabled()));
    }

    public record InviteRequest(String email, Role role) {
    }

    public record StatusRequest(boolean enabled) {
    }

    /** {@code pending}: todavía no eligió su contraseña desde la invitación. */
    public record UserResponse(UUID id, String email, Role role, boolean enabled, boolean pending) {
        static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getEmail(), user.getRole(), user.isEnabled(),
                    !user.hasPassword());
        }
    }
}
