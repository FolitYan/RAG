package com.fyal.bookhub.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
class CatalogRepository {

    record Owned(long ragBookId, String readStatus, int progressChapter) {
    }

    private final JdbcTemplate jdbc;

    CatalogRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    long create(long ownerId, long ragBookId, String title) {
        Long id = jdbc.queryForObject(
                "INSERT INTO catalog_books (owner_id, rag_book_id, title) VALUES (?, ?, ?) RETURNING id",
                Long.class, ownerId, ragBookId, title);
        return id;
    }

    List<CatalogBookDto> list(long ownerId) {
        return jdbc.query("""
                SELECT cb.id, rb.title, rb.status, rb.error_message, cb.read_status, cb.progress_chapter,
                       (SELECT count(*) FROM book_chapters bc WHERE bc.book_id = cb.rag_book_id) AS chapter_count
                FROM catalog_books cb
                JOIN rag_books rb ON rb.id = cb.rag_book_id
                WHERE cb.owner_id = ?
                ORDER BY cb.created_at DESC
                """, (rs, n) -> new CatalogBookDto(
                rs.getLong("id"),
                rs.getString("title"),
                rs.getString("status"),
                rs.getString("error_message"),
                rs.getString("read_status"),
                rs.getInt("progress_chapter"),
                rs.getInt("chapter_count")), ownerId);
    }

    Optional<Owned> findOwned(long id, long ownerId) {
        return jdbc.query(
                "SELECT rag_book_id, read_status, progress_chapter FROM catalog_books WHERE id = ? AND owner_id = ?",
                (rs, n) -> new Owned(rs.getLong("rag_book_id"), rs.getString("read_status"),
                        rs.getInt("progress_chapter")),
                id, ownerId).stream().findFirst();
    }

    int updateStatus(long id, long ownerId, String readStatus) {
        return jdbc.update("UPDATE catalog_books SET read_status = ? WHERE id = ? AND owner_id = ?",
                readStatus, id, ownerId);
    }

    int updateProgress(long id, long ownerId, int progress) {
        return jdbc.update("""
                UPDATE catalog_books
                SET progress_chapter = GREATEST(0, LEAST(?,
                    (SELECT count(*) FROM book_chapters WHERE book_id = catalog_books.rag_book_id) - 1))
                WHERE id = ? AND owner_id = ?
                """, progress, id, ownerId);
    }
}