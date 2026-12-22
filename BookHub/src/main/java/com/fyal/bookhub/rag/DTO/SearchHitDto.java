package com.fyal.bookhub.rag.DTO;

public record SearchHitDto(int chapterIndex, int chunkIndex, String chapterTitle, String content, double score) {
}