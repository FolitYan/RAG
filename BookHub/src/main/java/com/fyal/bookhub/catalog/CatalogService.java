package com.fyal.bookhub.catalog;

import com.fyal.bookhub.rag.RagApi;
import com.fyal.bookhub.rag.internal.DTO.*;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

@Service
class CatalogService {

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
        return repository.create(ownerId, result.bookId(), title);
    }

    void delete(long ownerId, long id) {
        CatalogRepository.Owned book = owned(ownerId, id);
        ragApi.deleteBook(book.ragBookId()); // остальное удалится каскадом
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

    List<ChapterInfoDto> chapters(long ownerId, long id) {
        return ragApi.listChapters(owned(ownerId, id).ragBookId());
    }

    ChapterTextDto chapter(long ownerId, long id, int index) {
        return ragApi.findChapter(owned(ownerId, id).ragBookId(), index)
                .orElseThrow(() -> new NoSuchElementException("Часть не найдена"));
    }

    AskAnswerDto ask(long ownerId, long id, String question) {
        CatalogRepository.Owned book = owned(ownerId, id);
        // Антиспойлер: предел берём из прогресса на сервере. У прочитанной книги предела нет.
        Integer maxChapter = "FINISHED".equals(book.readStatus()) ? null : book.progressChapter();
        return ragApi.ask(new AskQuery(book.ragBookId(), question, maxChapter, 6));
    }

    private CatalogRepository.Owned owned(long ownerId, long id) {
        return repository.findOwned(id, ownerId)
                .orElseThrow(() -> new NoSuchElementException("Книга не найдена"));
    }
}