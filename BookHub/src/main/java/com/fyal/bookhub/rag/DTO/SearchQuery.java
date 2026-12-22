package com.fyal.bookhub.rag.DTO;

public record SearchQuery(long bookId, String text, Integer maxChapterIndex, int limit) {
}