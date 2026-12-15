package com.fyal.bookhub.rag.internal.DTO;

public record AskQuery(long bookId, String question, Integer maxChapterIndex, int limit) {
}