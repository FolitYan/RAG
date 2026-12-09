package com.fyal.bookhub.rag;

import java.util.List;
import java.util.Optional;

public interface RagApi {

    IngestionResult ingestBook(IngestBookCommand command);

    Optional<BookStatusDto> findBook(long bookId);

    List<SearchHitDto> search(SearchQuery query);

    AskAnswerDto ask(AskQuery query);

}