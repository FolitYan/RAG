package com.fyal.bookhub.rag.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.List;

/** Фоновая индексация книги: разбор -> нарезка -> сохранение -> статус. */
@Component
public class BookIndexer {

    private static final Logger log = LoggerFactory.getLogger(BookIndexer.class);

    private final List<BookParser> parsers;
    private final TextChunker chunker;
    private final RagBookRepository repository;

    BookIndexer(List<BookParser> parsers, TextChunker chunker, RagBookRepository repository) {
        this.parsers = parsers;
        this.chunker = chunker;
        this.repository = repository;
    }

    @Async
    public void index(long bookId, String fileName, byte[] content) {
        try {
            BookParser parser = parsers.stream()
                    .filter(p -> p.supports(fileName))
                    .findFirst()
                    .orElseThrow(() -> new BookParseException("Формат файла не поддерживается: " + fileName));

            ParsedBook book = parser.parse(content, fileName);
            List<Chunk> chunks = book.chapters().stream()
                    .flatMap(chapter -> chunker.split(chapter).stream())
                    .toList();
            if (chunks.isEmpty()) {
                throw new BookParseException("В книге не найден текст");
            }

            repository.replaceChunks(bookId, cut(book.title(), 500), chunks);
            // TODO(день 2): здесь появится шаг "посчитать эмбеддинги", и READY будет только после него
            repository.markReady(bookId);
            log.info("Книга {} проиндексирована: {} глав, {} фрагментов", bookId, book.chapters().size(), chunks.size());
        } catch (Exception e) {
            log.error("Не удалось проиндексировать книгу {}", bookId, e);
            repository.markFailed(bookId, cut(e.getMessage(), 1000));
        }
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}