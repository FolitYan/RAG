CREATE EXTENSION IF NOT EXISTS vector;

       -- Книги
CREATE TABLE rag_books (
                           id         BIGSERIAL PRIMARY KEY,
                           title      VARCHAR(500) NOT NULL,
                           status     VARCHAR(20)  NOT NULL DEFAULT 'PROCESSING',
                           created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- чанки
CREATE TABLE book_chunks (
                             id            BIGSERIAL PRIMARY KEY,
                             book_id       BIGINT       NOT NULL REFERENCES rag_books(id) ON DELETE CASCADE,
                             chapter_index INT          NOT NULL,
                             chunk_index   INT          NOT NULL,
                             chapter_title VARCHAR(500),
                             content       TEXT         NOT NULL
);

CREATE INDEX idx_chunks_book_chapter ON book_chunks(book_id, chapter_index);