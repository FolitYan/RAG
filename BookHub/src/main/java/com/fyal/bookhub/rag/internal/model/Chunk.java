package com.fyal.bookhub.rag.internal.model;

/** Кусочек текста, который попадёт в базу. */
public record Chunk(int chapterIndex, int chunkIndex, String chapterTitle, String content) {
}