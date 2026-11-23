package com.fyal.bookhub.rag;

public record BookStatusDto(long bookId, String title, BookStatus status, String errorMessage) {
}