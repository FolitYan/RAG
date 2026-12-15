package com.fyal.bookhub.rag.internal.DTO;

public record IngestBookCommand(Long ownerId, Long externalBookId, String fileName, byte[] content) {
}