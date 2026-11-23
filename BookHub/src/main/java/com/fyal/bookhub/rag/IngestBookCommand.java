package com.fyal.bookhub.rag;

public record IngestBookCommand(Long ownerId, Long externalBookId, String fileName, byte[] content) {
}