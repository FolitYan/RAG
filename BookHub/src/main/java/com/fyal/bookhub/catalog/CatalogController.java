package com.fyal.bookhub.catalog;

import com.fyal.bookhub.auth.AuthUser;
import com.fyal.bookhub.rag.DTO.AskAnswerDto;
import com.fyal.bookhub.rag.DTO.ChapterInfoDto;
import com.fyal.bookhub.rag.DTO.ChapterTextDto;
import com.fyal.bookhub.rag.DTO.VectorStateDto;
import com.fyal.bookhub.rag.internal.ai.EmbeddingException;
import com.fyal.bookhub.rag.internal.ai.LlmException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/books")
class CatalogController {

    private final CatalogService service;

    CatalogController(CatalogService service) {
        this.service = service;
    }

    record UpdateRequest(String readStatus, Integer progressChapter) {
    }

    record AskBody(String question, Boolean wholeBook, List<String> history, String answerLength) {}

    @GetMapping
    List<CatalogBookDto> list(@AuthenticationPrincipal AuthUser user) {
        return service.list(user.id());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Map<String, Long>> upload(@AuthenticationPrincipal AuthUser user,
                                             @RequestParam("file") MultipartFile file) throws IOException {
        long id = service.upload(user.id(), file.getOriginalFilename(), file.getBytes());
        return ResponseEntity.accepted().body(Map.of("id", id));
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id) {
        service.delete(user.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}")
    ResponseEntity<Void> update(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id,
                                @RequestBody UpdateRequest request) {
        service.update(user.id(), id, request.readStatus(), request.progressChapter());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/retry")
    ResponseEntity<Void> retry(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id) {
        service.retry(user.id(), id);
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/{id}/cover")
    ResponseEntity<byte[]> cover(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id) {
        return service.cover(user.id(), id)
                .map(bytes -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)).cachePrivate())
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/chapters")
    List<ChapterInfoDto> chapters(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id) {
        return service.chapters(user.id(), id);
    }

    @GetMapping("/{id}/chapters/{index}")
    ChapterTextDto chapter(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id,
                           @PathVariable("index") int index) {
        return service.chapter(user.id(), id, index);
    }

    @PostMapping("/{id}/vectorize")
    VectorStateDto vectorize(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id) {
        return service.vectorize(user.id(), id);
    }

    @GetMapping("/{id}/vector")
    VectorStateDto vectorState(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id) {
        return service.vectorState(user.id(), id);
    }

    @PostMapping("/{id}/ask")
    AskAnswerDto ask(@AuthenticationPrincipal AuthUser user, @PathVariable("id") long id,
                     @RequestBody AskBody body) {
        return service.ask(user.id(), id, body.question(), Boolean.TRUE.equals(body.wholeBook()),
                body.history(), body.answerLength());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<Map<String, String>> conflict(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    ResponseEntity<Map<String, String>> notFound(NoSuchElementException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler({LlmException.class, EmbeddingException.class})
    ResponseEntity<Map<String, String>> upstream(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
    }
}
