package com.fyal.bookhub.rag.internal;

/** Кусочек текста, который попадёт в базу. */
record Chunk(int chapterIndex, int chunkIndex, String chapterTitle, String content) {
}