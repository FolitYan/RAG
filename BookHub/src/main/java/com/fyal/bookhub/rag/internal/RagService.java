package com.fyal.bookhub.rag.internal;

import com.fyal.bookhub.rag.BookStatus;
import com.fyal.bookhub.rag.BookStatusDto;
import com.fyal.bookhub.rag.IngestBookCommand;
import com.fyal.bookhub.rag.IngestionResult;
import com.fyal.bookhub.rag.RagApi;
import com.fyal.bookhub.rag.SearchHitDto;
import com.fyal.bookhub.rag.SearchQuery;
import com.fyal.bookhub.rag.internal.ingestion.BookIndexer;
import com.fyal.bookhub.rag.internal.search.ChunkSearcher;
import com.fyal.bookhub.rag.internal.storage.RagBookRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

@Service
class RagService implements RagApi {

    private static final int MAX_TITLE = 500;
    private static final int MAX_LIMIT = 20;
    private static final int MAX_QUERY_CHARS = 500;

    private final RagBookRepository repository;
    private final BookIndexer indexer;
    private final ChunkSearcher searcher;

    RagService(RagBookRepository repository, BookIndexer indexer, ChunkSearcher searcher) {
        this.repository = repository;
        this.indexer = indexer;
        this.searcher = searcher;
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

    @Override
    public List<SearchHitDto> search(SearchQuery query) {
        if (query == null || query.text() == null || query.text().isBlank()) {
            throw new IllegalArgumentException("Пустой поисковый запрос");
        }
        if (repository.findById(query.bookId()).isEmpty()) {
            throw new NoSuchElementException("Книга не найдена: " + query.bookId());
        }
        String text = query.text().strip();
        if (text.length() > MAX_QUERY_CHARS) {
            text = text.substring(0, MAX_QUERY_CHARS);
        }
        int limit = Math.min(Math.max(query.limit(), 1), MAX_LIMIT);
        return searcher.search(query.bookId(), text, query.maxChapterIndex(), limit);
    }
}