package com.fyal.bookhub.rag.internal;

import com.fyal.bookhub.rag.BookStatus;
import com.fyal.bookhub.rag.BookStatusDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.util.List;
import java.util.Optional;


@Repository
public class RagBookRepository {

    private final JdbcTemplate jdbc;

    RagBookRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }


    public long createBook(String title, Long ownerId, Long externalBookId) {
        Long id = jdbc.queryForObject(
                "INSERT INTO rag_books (title, owner_id, external_book_id) VALUES (?, ?, ?) RETURNING id",
                new Object[]{title, ownerId, externalBookId},
                new int[]{Types.VARCHAR, Types.BIGINT, Types.BIGINT},
                Long.class);
        return id;
    }


    @Transactional
    public void replaceChunks(long bookId, String title, List<Chunk> chunks) {
        jdbc.update("UPDATE rag_books SET title = ? WHERE id = ?", title, bookId);
        jdbc.update("DELETE FROM book_chunks WHERE book_id = ?", bookId);
        jdbc.batchUpdate("""
                INSERT INTO book_chunks (book_id, chapter_index, chunk_index, chapter_title, content)
                VALUES (?, ?, ?, ?, ?)
                """, chunks, 500, (ps, c) -> {
            ps.setLong(1, bookId);
            ps.setInt(2, c.chapterIndex());
            ps.setInt(3, c.chunkIndex());
            ps.setString(4, c.chapterTitle());
            ps.setString(5, c.content());
        });
    }

    public void markReady(long bookId) {
        jdbc.update("UPDATE rag_books SET status = ?, error_message = NULL WHERE id = ?",
                BookStatus.READY.name(), bookId);
    }

    public void markFailed(long bookId, String message) {
        jdbc.update("UPDATE rag_books SET status = ?, error_message = ? WHERE id = ?",
                BookStatus.FAILED.name(), message, bookId);
    }

    public Optional<BookStatusDto> findById(long bookId) {
        return jdbc.query(
                "SELECT id, title, status, error_message FROM rag_books WHERE id = ?",
                (rs, rowNum) -> new BookStatusDto(
                        rs.getLong("id"),
                        rs.getString("title"),
                        BookStatus.valueOf(rs.getString("status")),
                        rs.getString("error_message")),
                bookId).stream().findFirst();
    }
}