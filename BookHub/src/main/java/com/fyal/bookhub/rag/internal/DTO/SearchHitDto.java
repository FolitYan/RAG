package com.fyal.bookhub.rag.internal.DTO;

public record SearchHitDto(int chapterIndex, int chunkIndex, String chapterTitle, String content, double score) {
}