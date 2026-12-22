package com.fyal.bookhub.rag.DTO;

import com.fyal.bookhub.rag.internal.model.BookStatus;

public record IngestionResult(long bookId, BookStatus status) {
}