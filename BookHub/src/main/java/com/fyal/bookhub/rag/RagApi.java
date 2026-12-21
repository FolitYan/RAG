package com.fyal.bookhub.rag;

import com.fyal.bookhub.rag.internal.DTO.*;

import java.util.List;
import java.util.Optional;

public interface RagApi {

    IngestionResult ingestBook(IngestBookCommand command);

    Optional<BookStatusDto> findBook(long bookId);

    List<SearchHitDto> search(SearchQuery query);

    AskAnswerDto ask(AskQuery query);

    List<ChapterInfoDto> listChapters(long bookId);

    Optional<ChapterTextDto> findChapter(long bookId, int chapterIndex);

    void deleteBook(long bookId);
}