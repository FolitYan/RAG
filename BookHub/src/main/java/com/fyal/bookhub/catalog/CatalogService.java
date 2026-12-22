package com.fyal.bookhub.catalog;

import com.fyal.bookhub.rag.DTO.*;
import com.fyal.bookhub.rag.RagApi;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

@Service
class CatalogService {

    final int ASK_TOP_K = 15;

    private static final Set<String> READ_STATUSES = Set.of("READING", "FINISHED");

    private final CatalogRepository repository;
    private final RagApi ragApi;

    CatalogService(CatalogRepository repository, RagApi ragApi) {
        this.repository = repository;
        this.ragApi = ragApi;
    }

    List<CatalogBookDto> list(long ownerId) {
        return repository.list(ownerId);
    }

    long upload(long ownerId, String fileName, byte[] content) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("Не указано имя файла");
        }
        IngestionResult result = ragApi.ingestBook(new IngestBookCommand(null, null, fileName, content));
        String title = fileName.length() > 500 ? fileName.substring(0, 500) : fileName;
        CoverExtractor.Meta meta = CoverExtractor.extract(fileName, content);
        long id = repository.create(ownerId, result.bookId(), title, meta.author());
        repository.saveFile(id, fileName, content, meta.cover());
        return id;
    }

    void retry(long ownerId, long id) {
        CatalogRepository.Owned book = owned(ownerId, id);
        BookStatusDto status = ragApi.findBook(book.ragBookId())
                .orElseThrow(() -> new NoSuchElementException("Книга не найдена"));
        if (!"FAILED".equals(status.status().name())) {
            throw new IllegalArgumentException("Переотправлять можно только книгу с ошибкой");
        }
        CatalogRepository.StoredFile file = repository.findFile(id, ownerId)
                .orElseThrow(() -> new NoSuchElementException(
                        "Исходный файл не сохранён: удали книгу и загрузи её заново"));
        ragApi.reindexBook(book.ragBookId(), file.fileName(), file.content());
        CoverExtractor.Meta meta = CoverExtractor.extract(file.fileName(), file.content());
        if (meta.cover() != null) {
            repository.updateCover(id, meta.cover());
        }
        if (meta.author() != null) {
            repository.updateAuthor(id, meta.author());
        }
    }

    void delete(long ownerId, long id) {
        CatalogRepository.Owned book = owned(ownerId, id);
        ragApi.deleteBook(book.ragBookId());
    }

    void update(long ownerId, long id, String readStatus, Integer progress) {
        owned(ownerId, id);
        if (readStatus != null) {
            if (!READ_STATUSES.contains(readStatus)) {
                throw new IllegalArgumentException("Неизвестный статус: " + readStatus);
            }
            repository.updateStatus(id, ownerId, readStatus);
        }
        if (progress != null) {
            repository.updateProgress(id, ownerId, progress);
        }
    }

    Optional<byte[]> cover(long ownerId, long id) {
        return repository.findCover(id, ownerId);
    }

    List<ChapterInfoDto> chapters(long ownerId, long id) {
        return ragApi.listChapters(owned(ownerId, id).ragBookId());
    }

    ChapterTextDto chapter(long ownerId, long id, int index) {
        return ragApi.findChapter(owned(ownerId, id).ragBookId(), index)
                .orElseThrow(() -> new NoSuchElementException("Часть не найдена"));
    }

    VectorStateDto vectorize(long ownerId, long id) {
        return ragApi.startVectorization(owned(ownerId, id).ragBookId());
    }

    VectorStateDto vectorState(long ownerId, long id) {
        return ragApi.vectorState(owned(ownerId, id).ragBookId());
    }

    AskAnswerDto ask(long ownerId, long id, String question, boolean wholeBook,
                     List<String> history, String answerLength) {
        CatalogRepository.Owned book = owned(ownerId, id);
        VectorStateDto vectors = ragApi.vectorState(book.ragBookId());
        if (!"READY".equals(vectors.status())) {
            throw new IllegalStateException("Книга ещё не подготовлена к вопросам. Открой чат заново.");
        }
        Integer maxChapter = (wholeBook || "FINISHED".equals(book.readStatus())) ? null : book.progressChapter();

        List<String> safeHistory = history == null ? List.of() : history.stream()
                .filter(h -> h != null && !h.isBlank())
                .map(h -> h.length() > 500 ? h.substring(0, 500) : h)
                .skip(Math.max(0, history.size() - 6))
                .toList();
        String style = "long".equals(answerLength) ? "long" : "short";

        return ragApi.ask(new AskQuery(book.ragBookId(), question, maxChapter, ASK_TOP_K, safeHistory, style));
    }

    ProfileDto profile(long userId, String email) {
        return new ProfileDto(email, repository.registeredAt(userId));
    }

    private CatalogRepository.Owned owned(long ownerId, long id) {
        return repository.findOwned(id, ownerId)
                .orElseThrow(() -> new NoSuchElementException("Книга не найдена"));
    }
}
