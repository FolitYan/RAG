package com.fyal.bookhub.rag;

public enum BookStatus {
    PROCESSING,   // книга принята, идёт разбор
    READY,        // можно искать по книге
    FAILED        // разбор не удался
}