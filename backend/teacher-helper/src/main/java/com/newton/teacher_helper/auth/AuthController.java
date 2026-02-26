package com.newton.teacher_helper.auth;

import com.newton.teacher_helper.security.JwtTokenService;
import com.newton.teacher_helper.user.Role;
import com.newton.teacher_helper.user.RoleName;
import com.newton.teacher_helper.user.RoleRepository;
import com.newton.teacher_helper.user.User;
import com.newton.teacher_helper.user.UserRepository;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtTokenService jwtTokenService;

    public AuthController(UserRepository userRepository,
                          RoleRepository roleRepository,
                          PasswordEncoder passwordEncoder,
                          AuthenticationManager authenticationManager,
                          JwtTokenService jwtTokenService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtTokenService = jwtTokenService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthDtos.UserResponse> register(@Valid @RequestBody AuthDtos.RegisterUserRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            return ResponseEntity.badRequest().build();
        }

        User user = new User();
        user.setEmail(request.email());
        user.setFullName(request.fullName());
        user.setSchoolId(request.schoolId());
        user.setPasswordHash(passwordEncoder.encode(request.password()));

        Set<RoleName> requestedRoles = request.roles() == null || request.roles().isEmpty()
                ? Set.of(RoleName.TEACHER)
                : request.roles();

        for (RoleName roleName : requestedRoles) {
            Role role = roleRepository.findByName(roleName)
                    .orElseGet(() -> roleRepository.save(new Role(roleName)));
            user.addRole(role);
        }

        User saved = userRepository.save(user);

        AuthDtos.UserResponse body = mapToUserResponse(saved);
        return ResponseEntity
                .created(URI.create("/api/users/" + saved.getId()))
                .body(body);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthDtos.LoginResponse> login(@Valid @RequestBody AuthDtos.LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email(), request.password())
        );

        SecurityContextHolder.getContext().setAuthentication(authentication);

        User user = userRepository.findByEmail(request.email())
                .orElseThrow(); // should not happen as authentication succeeded

        List<String> roleNames = user.getRoles().stream()
                .map(role -> role.getName().name())
                .toList();

        String token = jwtTokenService.generateToken(user.getEmail(), roleNames);

        AuthDtos.UserResponse userResponse = mapToUserResponse(user);

        return ResponseEntity.ok(new AuthDtos.LoginResponse(token, userResponse));
    }

    private AuthDtos.UserResponse mapToUserResponse(User user) {
        Set<RoleName> roles = user.getRoles().stream()
                .map(Role::getName)
                .collect(Collectors.toSet());

        return new AuthDtos.UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getSchoolId(),
                user.isEnabled(),
                roles
        );
    }
}

