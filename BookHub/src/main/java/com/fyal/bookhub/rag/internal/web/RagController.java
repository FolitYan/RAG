package com.fyal.bookhub.rag.internal.web;

import com.fyal.bookhub.rag.*;
import com.fyal.bookhub.rag.internal.DTO.*;
import com.fyal.bookhub.rag.internal.ai.EmbeddingException;
import com.fyal.bookhub.rag.internal.ai.LlmException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/rag/books")
class RagController {

    private final RagApi ragApi;

    RagController(RagApi ragApi) {
        this.ragApi = ragApi;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<IngestionResult> upload(@RequestParam("file") MultipartFile file) throws IOException {
        // TODO(auth): ownerId брать из текущего пользователя, когда появятся регистрация и JWT
        IngestionResult result = ragApi.ingestBook(
                new IngestBookCommand(null, null, file.getOriginalFilename(), file.getBytes()));
        return ResponseEntity.accepted().body(result);
    }

    @GetMapping("/{id}")
    ResponseEntity<BookStatusDto> status(@PathVariable("id") long id) {
        return ragApi.findBook(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<String> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(e.getMessage());
    }

    @GetMapping("/{id}/search")
    List<SearchHitDto> search(@PathVariable("id") long id,
                              @RequestParam("q") String q,
                              @RequestParam(name = "maxChapter", required = false) Integer maxChapter,
                              @RequestParam(name = "limit", defaultValue = "5") int limit) {
        return ragApi.search(new SearchQuery(id, q, maxChapter, limit));
    }

    @ExceptionHandler(NoSuchElementException.class)
    ResponseEntity<String> notFound(NoSuchElementException e) {
        return ResponseEntity.status(404).body(e.getMessage());
    }

    @ExceptionHandler(EmbeddingException.class)
    ResponseEntity<String> embeddingFailed(EmbeddingException e) {
        return ResponseEntity.status(502).body(e.getMessage());
    }

    @PostMapping("/{id}/ask")
    public AskAnswerDto ask(@PathVariable long id, @RequestBody AskRequest request) {
        int limit = request.limit() == null ? 5 : request.limit();
        return ragApi.ask(new AskQuery(id, request.question(), request.maxChapter(), limit));
    }

    public record AskRequest(String question, Integer maxChapter, Integer limit) {
    }

    @ExceptionHandler(LlmException.class)
    public ResponseEntity<Map<String, String>> handleLlm(LlmException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
    }
}