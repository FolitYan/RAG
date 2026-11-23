package com.fyal.bookhub.rag.internal;

import java.util.List;

/** Результат разбора EPUB: название книги и список глав. */
record ParsedBook(String title, List<Chapter> chapters) {
}