package com.fyal.bookhub.rag.internal.model;

import java.util.List;

/** Результат разбора: название книги и список глав. */
public record ParsedBook(String title, List<Chapter> chapters) {
}