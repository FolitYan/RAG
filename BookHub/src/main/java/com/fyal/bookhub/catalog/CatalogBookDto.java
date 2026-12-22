package com.fyal.bookhub.catalog;

public record CatalogBookDto(long id,
                             String title,
                             String author,
                             String status,          // обработка файла: PROCESSING / READY / FAILED
                             String errorMessage,
                             String vectorStatus,    // подготовка к вопросам: NONE / PROCESSING / READY / FAILED
                             String vectorError,
                             String readStatus,      // READING / FINISHED
                             int progressChapter,
                             int chapterCount,
                             String fileName,
                             long fileSize,
                             boolean hasCover,
                             String createdAt) {
}
