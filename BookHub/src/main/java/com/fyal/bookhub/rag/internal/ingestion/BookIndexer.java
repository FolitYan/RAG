package com.fyal.bookhub.rag.internal.ingestion;

import com.fyal.bookhub.rag.internal.ai.EmbeddingClient;
import com.fyal.bookhub.rag.internal.ingestion.parser.BookParseException;
import com.fyal.bookhub.rag.internal.ingestion.parser.BookParser;
import com.fyal.bookhub.rag.internal.model.Chunk;
import com.fyal.bookhub.rag.internal.model.ParsedBook;
import com.fyal.bookhub.rag.internal.storage.RagBookRepository;
import com.fyal.bookhub.rag.internal.storage.RagBookRepository.ChunkRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.List;


@Component
public class BookIndexer {

    private static final Logger log = LoggerFactory.getLogger(BookIndexer.class);

    private final List<BookParser> parsers;
    private final TextChunker chunker;
    private final RagBookRepository repository;
    private final EmbeddingClient embeddings;

    BookIndexer(List<BookParser> parsers, TextChunker chunker, RagBookRepository repository,
                EmbeddingClient embeddings) {
        this.parsers = parsers;
        this.chunker = chunker;
        this.repository = repository;
        this.embeddings = embeddings;
    }

    @Async
    public void index(long bookId, String fileName, byte[] content) {
        try {
            BookParser parser = parsers.stream()
                    .filter(p -> p.supports(fileName))
                    .findFirst()
                    .orElseThrow(() -> new BookParseException("Формат файла не поддерживается: " + fileName));

            ParsedBook parsed = parser.parse(content, fileName);
            ParsedBook book = new ParsedBook(parsed.title(), ChapterSplitter.split(parsed.chapters()));

            List<Chunk> chunks = book.chapters().stream()
                    .flatMap(chapter -> chunker.split(chapter).stream())
                    .toList();
            if (chunks.isEmpty()) {
                throw new BookParseException("В книге не найден текст");
            }

            repository.replaceChunks(bookId, cut(book.title(), 500), chunks);
            repository.saveChapters(bookId, book.chapters());

            repository.markReady(bookId);
            log.info("Книга {} разобрана: {} глав, {} фрагментов", bookId, book.chapters().size(), chunks.size());
        } catch (Exception e) {
            log.error("Не удалось разобрать книгу {}", bookId, e);
            repository.markFailed(bookId, cut(e.getMessage(), 1000));
        }
    }

    @Async
    public void embed(long bookId) {
        try {
            List<ChunkRow> rows = repository.findChunksForEmbedding(bookId);
            if (rows.isEmpty()) {
                throw new IllegalStateException("У книги нет фрагментов для векторизации");
            }
            List<float[]> vectors = embeddings.embedDocuments(rows.stream().map(ChunkRow::content).toList());
            repository.saveEmbeddingRows(bookId, rows, vectors, embeddings.modelName());
            repository.markVectorsReady(bookId);
            log.info("Книга {}: построено {} векторов", bookId, vectors.size());
        } catch (Exception e) {
            log.error("Не удалось построить векторы для книги {}", bookId, e);
            repository.markVectorsFailed(bookId, cut(e.getMessage(), 1000));
        }
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
