package com.fyal.bookhub.rag.DTO;

/** Состояние подготовки книги к вопросам: NONE, PROCESSING, READY или FAILED. */
public record VectorStateDto(String status, String error) {
}
