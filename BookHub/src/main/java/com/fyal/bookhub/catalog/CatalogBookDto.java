package com.fyal.bookhub.catalog;

public record CatalogBookDto(long id,
                             String title,
                             String status,          // PROCESSING / READY / FAILED
                             String errorMessage,
                             String readStatus,      // READING / FINISHED
                             int progressChapter,
                             int chapterCount) {
}