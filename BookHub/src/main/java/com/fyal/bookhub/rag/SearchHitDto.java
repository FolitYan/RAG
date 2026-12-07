package com.fyal.bookhub.rag;

public record SearchHitDto(int chapterIndex, int chunkIndex, String chapterTitle, String content, double score) {
}