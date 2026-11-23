package com.fyal.bookhub.rag.internal;

/** Одна глава книги: номер, заголовок, чистый текст. */
record Chapter(int index, String title, String text) {
}