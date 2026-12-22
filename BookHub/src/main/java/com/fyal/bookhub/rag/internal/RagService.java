package com.fyal.bookhub.rag.internal;

import com.fyal.bookhub.rag.*;
import com.fyal.bookhub.rag.DTO.*;
import com.fyal.bookhub.rag.internal.answer.AnswerGenerator;
import com.fyal.bookhub.rag.internal.ingestion.BookIndexer;
import com.fyal.bookhub.rag.internal.model.BookStatus;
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
    private final AnswerGenerator answers;

    RagService(RagBookRepository repository, BookIndexer indexer, ChunkSearcher searcher, AnswerGenerator answers) {
        this.repository = repository;
        this.indexer = indexer;
        this.searcher = searcher;
        this.answers = answers;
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
        indexer.index(id, command.fileName(), command.content());
        return new IngestionResult(id, BookStatus.PROCESSING);
    }

    @Override
    public void reindexBook(long bookId, String fileName, byte[] content) {
        if (repository.findById(bookId).isEmpty()) {
            throw new NoSuchElementException("Книга не найдена: " + bookId);
        }
        repository.resetForReindex(bookId);
        indexer.index(bookId, fileName, content);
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


    @Override
    public AskAnswerDto ask(AskQuery query) {
        if (query.question() == null || query.question().isBlank()) {
            throw new IllegalArgumentException("Вопрос не должен быть пустым");
        }
        String question = query.question().strip();
        if (question.length() > 500) {
            question = question.substring(0, 500);
        }
        int limit = Math.max(1, Math.min(query.limit(), MAX_LIMIT));

        String standalone = answers.standalone(question, query.history());

        List<SearchHitDto> found = search(new SearchQuery(query.bookId(), standalone, query.maxChapterIndex(), limit));
        if (found.isEmpty()) {
            return new AskAnswerDto("В найденных фрагментах ответа на этот вопрос нет.", List.of());
        }
        List<SearchHitDto> used = answers.select(found);
        String answer = answers.answer(standalone, used, query.style());
        return new AskAnswerDto(answer, used);
    }

    @Override
    public List<ChapterInfoDto> listChapters(long bookId) {
        return repository.listChapters(bookId);
    }

    @Override
    public Optional<ChapterTextDto> findChapter(long bookId, int chapterIndex) {
        return repository.findChapter(bookId, chapterIndex);
    }

    @Override
    public VectorStateDto startVectorization(long bookId) {
        BookStatusDto book = repository.findById(bookId)
                .orElseThrow(() -> new NoSuchElementException("Книга не найдена: " + bookId));
        if (book.status() != BookStatus.READY) {
            throw new IllegalStateException("Книга ещё не обработана");
        }
        if (repository.tryStartVectorization(bookId)) {
            indexer.embed(bookId);
        }
        return vectorState(bookId);
    }

    @Override
    public VectorStateDto vectorState(long bookId) {
        return repository.vectorState(bookId)
                .orElseThrow(() -> new NoSuchElementException("Книга не найдена: " + bookId));
    }

    @Override
    public void deleteBook(long bookId) {
        repository.deleteBook(bookId);
    }
}