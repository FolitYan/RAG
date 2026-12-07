package com.fyal.bookhub.rag.internal.ingestion.parser;

public class BookParseException extends RuntimeException {

    public BookParseException(String message) {
        super(message);
    }

    BookParseException(String message, Throwable cause) {
        super(message, cause);
    }
}