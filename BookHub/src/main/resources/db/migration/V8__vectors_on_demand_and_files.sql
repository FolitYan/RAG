-- Книга читается сразу после загрузки, а векторы для вопросов строятся позже,
-- при первом открытии чата. NONE -> PROCESSING -> READY (или FAILED).
ALTER TABLE rag_books ADD COLUMN vector_status VARCHAR(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE rag_books ADD COLUMN vector_error  VARCHAR(1000);

-- Книги, у которых векторы уже построены раньше, считаем готовыми к вопросам
UPDATE rag_books SET vector_status = 'READY'
WHERE status = 'READY'
  AND EXISTS (SELECT 1 FROM book_chunks c WHERE c.book_id = rag_books.id AND c.embedding IS NOT NULL);

-- Исходный файл (для кнопки «Переотправить») и обложка (JPEG)
CREATE TABLE catalog_book_files (
    catalog_book_id BIGINT       PRIMARY KEY REFERENCES catalog_books (id) ON DELETE CASCADE,
    file_name       VARCHAR(500) NOT NULL,
    content         BYTEA        NOT NULL,
    cover           BYTEA
);
