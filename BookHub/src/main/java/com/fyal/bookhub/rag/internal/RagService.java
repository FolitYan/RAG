package com.fyal.bookhub.rag.internal;

import com.fyal.bookhub.rag.BookStatus;
import com.fyal.bookhub.rag.BookStatusDto;
import com.fyal.bookhub.rag.IngestBookCommand;
import com.fyal.bookhub.rag.IngestionResult;
import com.fyal.bookhub.rag.RagApi;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
class RagService implements RagApi {

    private static final int MAX_TITLE = 500;

    private final RagBookRepository repository;
    private final BookIndexer indexer;

    RagService(RagBookRepository repository, BookIndexer indexer) {
        this.repository = repository;
        this.indexer = indexer;
    }

    @Override
    public IngestionResult ingestBook(IngestBookCommand command) {
        if (command == null || command.fileName() == null || command.fileName().isBlank()) {
            throw new IllegalArgumentException("Не указано имя файла");
        }
        if (command.content() == null || command.content().length == 0) {
            throw new IllegalArgumentException("Файл пуст");
        }
        String name = command.fileName().length() > MAX_TITLE
                ? command.fileName().substring(0, MAX_TITLE)
                : command.fileName();

        long id = repository.createBook(name, command.ownerId(), command.externalBookId());
        indexer.index(id, command.fileName(), command.content());   // уходит в фон, ответ сразу
        return new IngestionResult(id, BookStatus.PROCESSING);
    }

    @Override
    public Optional<BookStatusDto> findBook(long bookId) {
        return repository.findById(bookId);
    }
}