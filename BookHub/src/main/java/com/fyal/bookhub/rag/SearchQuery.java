package com.fyal.bookhub.rag;

public record SearchQuery(long bookId, String text, Integer maxChapterIndex, int limit) {
}