package com.shantanu.search.security;

import com.shantanu.search.entity.AppUser;
import com.shantanu.search.repository.AppUserRepository;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Safely creates or promotes an ADMIN user when ADMIN_EMAIL (and ADMIN_PASSWORD) are set. */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AppUserRepository userRepo;
    private final PasswordEncoder passwordEncoder;
    private final String adminEmail;
    private final String adminPassword;

    public AdminBootstrap(
            AppUserRepository userRepo,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.email:}") String adminEmail,
            @Value("${app.admin.password:}") String adminPassword) {
        this.userRepo = userRepo;
        this.passwordEncoder = passwordEncoder;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (adminEmail == null || adminEmail.isBlank()) {
            return;
        }
        String email = adminEmail.trim().toLowerCase(Locale.ROOT);
        userRepo.findByEmail(email).ifPresentOrElse(
                existing -> {
                    boolean changed = false;
                    if (!"ADMIN".equalsIgnoreCase(existing.getRole())) {
                        existing.setRole("ADMIN");
                        changed = true;
                    }
                    if (adminPassword != null && adminPassword.length() >= 6) {
                        existing.setPasswordHash(passwordEncoder.encode(adminPassword));
                        changed = true;
                    }
                    if (changed) {
                        userRepo.save(existing);
                        log.info("Promoted/updated ADMIN user: {}", email);
                    }
                },
                () -> {
                    if (adminPassword == null || adminPassword.length() < 6) {
                        log.warn("ADMIN_EMAIL is set but ADMIN_PASSWORD is missing or < 6 chars; skipping admin creation.");
                        return;
                    }
                    AppUser admin = new AppUser();
                    admin.setEmail(email);
                    admin.setPasswordHash(passwordEncoder.encode(adminPassword));
                    admin.setRole("ADMIN");
                    userRepo.save(admin);
                    log.info("Created bootstrap ADMIN user: {}", email);
                });
    }
}
