package com.fyal.bookhub.rag.internal;

import com.fyal.bookhub.rag.BookStatusDto;
import com.fyal.bookhub.rag.IngestBookCommand;
import com.fyal.bookhub.rag.IngestionResult;
import com.fyal.bookhub.rag.RagApi;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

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
}