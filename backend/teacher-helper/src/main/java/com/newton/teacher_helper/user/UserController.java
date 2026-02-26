package com.newton.teacher_helper.user;

import com.newton.teacher_helper.auth.AuthDtos;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class UserController {

    private final UserRepository userRepository;

    public UserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/users/me")
    public ResponseEntity<AuthDtos.UserResponse> getCurrentUser(@AuthenticationPrincipal UserDetails principal) {
        if (principal == null) {
            return ResponseEntity.status(401).build();
        }
        User user = userRepository.findByEmail(principal.getUsername()).orElse(null);
        if (user == null) {
            return ResponseEntity.status(404).build();
        }

        AuthDtos.UserResponse dto = new AuthDtos.UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getSchoolId(),
                user.isEnabled(),
                user.getRoles().stream().map(Role::getName).collect(Collectors.toSet())
        );
        return ResponseEntity.ok(dto);
    }

    /**
     * Basic user management endpoint – list all users.
     * Access is controlled via SecurityConfig (ADMIN role).
     */
    @GetMapping("/admin/users")
    public ResponseEntity<List<AuthDtos.UserResponse>> listUsers(Authentication authentication) {
        List<AuthDtos.UserResponse> users = userRepository.findAll().stream()
                .map(user -> new AuthDtos.UserResponse(
                        user.getId(),
                        user.getEmail(),
                        user.getFullName(),
                        user.getSchoolId(),
                        user.isEnabled(),
                        user.getRoles().stream().map(Role::getName).collect(Collectors.toSet())
                ))
                .toList();
        return ResponseEntity.ok(users);
    }
}

