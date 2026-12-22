package com.fyal.bookhub.rag.DTO;

public record IngestBookCommand(Long ownerId, Long externalBookId, String fileName, byte[] content) {
}