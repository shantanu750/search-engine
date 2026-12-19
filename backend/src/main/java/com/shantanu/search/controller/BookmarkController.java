package com.shantanu.search.controller;

import com.shantanu.search.entity.Bookmark;
import com.shantanu.search.entity.Page;
import com.shantanu.search.repository.BookmarkRepository;
import com.shantanu.search.repository.PageRepository;
import com.shantanu.search.security.JwtService;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/bookmarks")
public class BookmarkController {

    public record BookmarkItem(long pageId, String url, String title) {}

    private final BookmarkRepository bookmarkRepo;
    private final PageRepository pageRepo;

    public BookmarkController(BookmarkRepository bookmarkRepo, PageRepository pageRepo) {
        this.bookmarkRepo = bookmarkRepo;
        this.pageRepo = pageRepo;
    }

    @GetMapping
    public List<BookmarkItem> list(Authentication auth) {
        long userId = ((JwtService.Claims) auth.getPrincipal()).userId();
        List<Long> pageIds = bookmarkRepo.findByIdUserId(userId).stream()
                .map(b -> b.getId().getPageId())
                .toList();
        if (pageIds.isEmpty()) return List.of();
        return pageRepo.findAllById(pageIds).stream()
                .map(p -> new BookmarkItem(p.getId(), p.getUrl(), p.getTitle()))
                .toList();
    }

    @PostMapping("/{pageId}")
    public ResponseEntity<?> add(@PathVariable long pageId, Authentication auth) {
        if (!pageRepo.existsById(pageId)) {
            return ResponseEntity.notFound().build();
        }
        long userId = ((JwtService.Claims) auth.getPrincipal()).userId();
        Bookmark.Id id = new Bookmark.Id(userId, pageId);
        if (!bookmarkRepo.existsById(id)) {
            Bookmark b = new Bookmark();
            b.setId(id);
            bookmarkRepo.save(b);
        }
        return ResponseEntity.ok(Map.of("bookmarked", true, "pageId", pageId));
    }

    @DeleteMapping("/{pageId}")
    public ResponseEntity<?> remove(@PathVariable long pageId, Authentication auth) {
        long userId = ((JwtService.Claims) auth.getPrincipal()).userId();
        Bookmark.Id id = new Bookmark.Id(userId, pageId);
        if (bookmarkRepo.existsById(id)) {
            bookmarkRepo.deleteById(id);
        }
        return ResponseEntity.noContent().build();
    }
}
