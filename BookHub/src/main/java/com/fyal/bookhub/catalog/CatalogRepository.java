package com.fyal.bookhub.catalog;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Types;
import java.util.List;
import java.util.Optional;

@Repository
class CatalogRepository {

    record Owned(long ragBookId, String readStatus, int progressChapter) {
    }

    record StoredFile(String fileName, byte[] content) {
    }

    private final JdbcTemplate jdbc;

    CatalogRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    long create(long ownerId, long ragBookId, String title, String author) {
        Long id = jdbc.queryForObject(
                "INSERT INTO catalog_books (owner_id, rag_book_id, title, author) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, ownerId, ragBookId, title, author);
        return id;
    }

    void updateAuthor(long catalogBookId, String author) {
        jdbc.update("UPDATE catalog_books SET author = ? WHERE id = ?", author, catalogBookId);
    }

    void saveFile(long catalogBookId, String fileName, byte[] content, byte[] cover) {
        jdbc.update("INSERT INTO catalog_book_files (catalog_book_id, file_name, content, cover) VALUES (?, ?, ?, ?)",
                ps -> {
                    ps.setLong(1, catalogBookId);
                    ps.setString(2, fileName);
                    ps.setBytes(3, content);
                    if (cover == null) {
                        ps.setNull(4, Types.BINARY);
                    } else {
                        ps.setBytes(4, cover);
                    }
                });
    }

    void updateCover(long catalogBookId, byte[] cover) {
        jdbc.update("UPDATE catalog_book_files SET cover = ? WHERE catalog_book_id = ?", cover, catalogBookId);
    }

    Optional<StoredFile> findFile(long id, long ownerId) {
        return jdbc.query("""
                SELECT f.file_name, f.content
                FROM catalog_book_files f
                JOIN catalog_books cb ON cb.id = f.catalog_book_id
                WHERE cb.id = ? AND cb.owner_id = ?
                """, (rs, n) -> new StoredFile(rs.getString(1), rs.getBytes(2)), id, ownerId)
                .stream().findFirst();
    }

    Optional<byte[]> findCover(long id, long ownerId) {
        return jdbc.query("""
                SELECT f.cover
                FROM catalog_book_files f
                JOIN catalog_books cb ON cb.id = f.catalog_book_id
                WHERE cb.id = ? AND cb.owner_id = ? AND f.cover IS NOT NULL
                """, (rs, n) -> rs.getBytes(1), id, ownerId)
                .stream().findFirst();
    }

    List<CatalogBookDto> list(long ownerId) {
        return jdbc.query("""
                SELECT cb.id, rb.title, cb.author, rb.status, rb.error_message, rb.vector_status, rb.vector_error,
                       cb.read_status, cb.progress_chapter, cb.created_at,
                       f.file_name, octet_length(f.content) AS file_size, (f.cover IS NOT NULL) AS has_cover,
                       (SELECT count(*) FROM book_chapters bc WHERE bc.book_id = cb.rag_book_id) AS chapter_count
                FROM catalog_books cb
                JOIN rag_books rb ON rb.id = cb.rag_book_id
                LEFT JOIN catalog_book_files f ON f.catalog_book_id = cb.id
                WHERE cb.owner_id = ?
                ORDER BY cb.created_at DESC
                """, (rs, n) -> new CatalogBookDto(
                rs.getLong("id"),
                rs.getString("title"),
                rs.getString("author"),
                rs.getString("status"),
                rs.getString("error_message"),
                rs.getString("vector_status"),
                rs.getString("vector_error"),
                rs.getString("read_status"),
                rs.getInt("progress_chapter"),
                rs.getInt("chapter_count"),
                rs.getString("file_name"),
                rs.getLong("file_size"),
                rs.getBoolean("has_cover"),
                rs.getTimestamp("created_at").toInstant().toString()), ownerId);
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

    String registeredAt(long userId) {
        return jdbc.query("SELECT created_at FROM users WHERE id = ?",
                (rs, n) -> rs.getTimestamp(1).toInstant().toString(), userId)
                .stream().findFirst().orElse(null);
    }
}
