package com.fyal.bookhub.rag.internal.DTO;

public record SearchQuery(long bookId, String text, Integer maxChapterIndex, int limit) {
}