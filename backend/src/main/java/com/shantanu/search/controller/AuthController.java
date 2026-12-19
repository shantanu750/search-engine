package com.shantanu.search.controller;

import com.shantanu.search.entity.AppUser;
import com.shantanu.search.repository.AppUserRepository;
import com.shantanu.search.security.JwtService;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    public record AuthRequest(String email, String password) {}
    public record AuthResponse(String token, long userId, String email, String role) {}

    private final AppUserRepository userRepo;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(
            AppUserRepository userRepo,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepo = userRepo;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody AuthRequest req) {
        if (req.email() == null || req.email().isBlank() || req.password() == null || req.password().length() < 6) {
            return ResponseEntity.badRequest().body(Map.of("error", "Valid email and password (min 6 chars) required"));
        }
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (userRepo.existsByEmail(email)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Email already registered"));
        }

        AppUser user = new AppUser();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setRole("USER");
        user = userRepo.save(user);

        String token = jwtService.issue(user.getId(), user.getEmail(), user.getRole());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new AuthResponse(token, user.getId(), user.getEmail(), user.getRole()));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody AuthRequest req) {
        if (req.email() == null || req.password() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid credentials"));
        }
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        return userRepo.findByEmail(email)
                .filter(u -> passwordEncoder.matches(req.password(), u.getPasswordHash()))
                .<ResponseEntity<?>>map(u -> {
                    String token = jwtService.issue(u.getId(), u.getEmail(), u.getRole());
                    return ResponseEntity.ok(new AuthResponse(token, u.getId(), u.getEmail(), u.getRole()));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Invalid credentials")));
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(Authentication auth) {
        JwtService.Claims claims = (JwtService.Claims) auth.getPrincipal();
        return ResponseEntity.ok(Map.of(
                "userId", claims.userId(),
                "email", claims.email(),
                "role", claims.role()));
    }
}
