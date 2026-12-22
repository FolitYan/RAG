package com.fyal.bookhub.rag;

import com.fyal.bookhub.rag.DTO.*;

import java.util.List;
import java.util.Optional;

public interface RagApi {

    IngestionResult ingestBook(IngestBookCommand command);

    void reindexBook(long bookId, String fileName, byte[] content);

    Optional<BookStatusDto> findBook(long bookId);

    List<SearchHitDto> search(SearchQuery query);

    AskAnswerDto ask(AskQuery query);

    List<ChapterInfoDto> listChapters(long bookId);

    Optional<ChapterTextDto> findChapter(long bookId, int chapterIndex);

    VectorStateDto startVectorization(long bookId);

    VectorStateDto vectorState(long bookId);

    void deleteBook(long bookId);
}
