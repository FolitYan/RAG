CREATE TABLE book_chapters (
                               book_id       BIGINT       NOT NULL REFERENCES rag_books (id) ON DELETE CASCADE,
                               chapter_index INT          NOT NULL,
                               chapter_title VARCHAR(500) NOT NULL,
                               content       TEXT         NOT NULL,
                               PRIMARY KEY (book_id, chapter_index)
);

CREATE TABLE catalog_books (
                               id               BIGSERIAL PRIMARY KEY,
                               owner_id         BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
                               rag_book_id      BIGINT       NOT NULL UNIQUE REFERENCES rag_books (id) ON DELETE CASCADE,
                               title            VARCHAR(500) NOT NULL,
                               read_status      VARCHAR(20)  NOT NULL DEFAULT 'READING',
                               progress_chapter INT          NOT NULL DEFAULT 0,
                               created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_catalog_books_owner ON catalog_books (owner_id);