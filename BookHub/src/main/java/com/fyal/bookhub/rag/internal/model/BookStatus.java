package com.fyal.bookhub.rag.internal.model;

public enum BookStatus {
    PROCESSING,   // книга принята, идёт разбор
    READY,        // можно искать по книге
    FAILED        // разбор не удался
}