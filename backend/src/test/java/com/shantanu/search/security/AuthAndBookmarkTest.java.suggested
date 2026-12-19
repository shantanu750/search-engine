package com.shantanu.search.security;

import static org.junit.jupiter.api.Assertions.*;

import com.shantanu.search.crawler.Hashing;
import com.shantanu.search.entity.AppUser;
import com.shantanu.search.entity.Bookmark;
import com.shantanu.search.entity.Page;
import com.shantanu.search.repository.AppUserRepository;
import com.shantanu.search.repository.BookmarkRepository;
import com.shantanu.search.repository.PageRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest
class AuthAndBookmarkTest {

    @Autowired JwtService jwtService;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired AppUserRepository userRepo;
    @Autowired BookmarkRepository bookmarkRepo;
    @Autowired PageRepository pageRepo;

    private Long createdUserId;
    private Long createdPageId;

    @AfterEach
    void cleanUp() {
        if (createdUserId != null && createdPageId != null) {
            Bookmark.Id id = new Bookmark.Id(createdUserId, createdPageId);
            if (bookmarkRepo.existsById(id)) bookmarkRepo.deleteById(id);
        }
        if (createdUserId != null) userRepo.deleteById(createdUserId);
        if (createdPageId != null) pageRepo.deleteById(createdPageId);
        createdUserId = null;
        createdPageId = null;
    }

    @Test
    void issuesAndVerifiesJwtAndRejectsTamperedToken() {
        String token = jwtService.issue(42L, "dev@example.com", "USER");
        Optional<JwtService.Claims> claims = jwtService.verify(token);
        assertTrue(claims.isPresent());
        assertEquals(42L, claims.get().userId());
        assertEquals("dev@example.com", claims.get().email());
        assertEquals("USER", claims.get().role());

        assertTrue(jwtService.verify(token + "tampered").isEmpty());
    }

    @Test
    void hashesPasswordAndSavesBookmarkForUser() {
        AppUser user = new AppUser();
        user.setEmail("jwt-test-" + System.currentTimeMillis() + "@example.com");
        user.setPasswordHash(passwordEncoder.encode("secret123"));
        user.setRole("USER");
        user = userRepo.save(user);
        createdUserId = user.getId();

        assertTrue(passwordEncoder.matches("secret123", user.getPasswordHash()));
        assertFalse(passwordEncoder.matches("wrongpass", user.getPasswordHash()));

        Page p = new Page();
        String url = "https://bm.test.local/" + System.currentTimeMillis();
        p.setUrl(url);
        p.setUrlHash(Hashing.sha256Hex(url));
        p.setContentHash(Hashing.sha256Hex("hello"));
        p.setTitle("Bookmarked Page");
        p.setContent("hello");
        p.setLang("en");
        p.setDocLength(1L);
        p.setHttpStatus(200);
        p.setIsDeleted("N");
        p.setFetchedAt(LocalDateTime.now());
        p = pageRepo.save(p);
        createdPageId = p.getId();

        Bookmark b = new Bookmark();
        b.setId(new Bookmark.Id(createdUserId, createdPageId));
        bookmarkRepo.save(b);

        assertEquals(1, bookmarkRepo.findByIdUserId(createdUserId).size());
    }
}
