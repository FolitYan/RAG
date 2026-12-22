package com.fyal.bookhub.rag.DTO;

import java.util.List;

public record AskQuery(long bookId, String question, Integer maxChapterIndex, int limit,
                       List<String> history, String style) {

    public AskQuery {
        history = history == null ? List.of() : history;
    }

    public AskQuery(long bookId, String question, Integer maxChapterIndex, int limit) {
        this(bookId, question, maxChapterIndex, limit, List.of(), "short");
    }
}