package com.fyal.bookhub.rag.internal.DTO;

import com.fyal.bookhub.rag.internal.model.BookStatus;

public record BookStatusDto(long bookId, String title, BookStatus status, String errorMessage) {
}