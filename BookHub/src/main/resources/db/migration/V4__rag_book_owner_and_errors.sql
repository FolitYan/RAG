ALTER TABLE rag_books
    ADD COLUMN owner_id         BIGINT,
    ADD COLUMN external_book_id BIGINT,
    ADD COLUMN error_message    TEXT;

CREATE INDEX idx_rag_books_owner ON rag_books(owner_id);

CREATE UNIQUE INDEX uq_rag_books_external ON rag_books(external_book_id)
    WHERE external_book_id IS NOT NULL;

ALTER TABLE book_chunks
    ADD CONSTRAINT uq_chunk_position UNIQUE (book_id, chapter_index, chunk_index);