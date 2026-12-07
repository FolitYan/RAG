package com.fyal.bookhub.rag.internal.model;

/** Одна глава книги: номер, заголовок, чистый текст. */
public record Chapter(int index, String title, String text) {
}