package com.fyal.bookhub.rag.internal;

class BookParseException extends RuntimeException {

    BookParseException(String message) {
        super(message);
    }

    BookParseException(String message, Throwable cause) {
        super(message, cause);
    }
}