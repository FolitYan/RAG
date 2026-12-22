package com.fyal.bookhub.rag.internal.storage;

import com.fyal.bookhub.rag.DTO.BookStatusDto;
import com.fyal.bookhub.rag.DTO.ChapterInfoDto;
import com.fyal.bookhub.rag.DTO.ChapterTextDto;
import com.fyal.bookhub.rag.DTO.SearchHitDto;
import com.fyal.bookhub.rag.DTO.VectorStateDto;
import com.fyal.bookhub.rag.internal.model.BookStatus;
import com.fyal.bookhub.rag.internal.model.Chapter;
import com.fyal.bookhub.rag.internal.model.Chunk;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;


@Repository
public class RagBookRepository {

    public record ChunkRow(int chapterIndex, int chunkIndex, String content) {
    }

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

    public void resetForReindex(long bookId) {
        jdbc.update("""
                UPDATE rag_books
                SET status = ?, error_message = NULL, vector_status = 'NONE', vector_error = NULL
                WHERE id = ?
                """, BookStatus.PROCESSING.name(), bookId);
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

    @Transactional
    public void saveChapters(long bookId, List<Chapter> chapters) {
        jdbc.update("DELETE FROM book_chapters WHERE book_id = ?", bookId);
        jdbc.batchUpdate("""
                INSERT INTO book_chapters (book_id, chapter_index, chapter_title, content)
                VALUES (?, ?, ?, ?)
                """, chapters, 100, (ps, c) -> {
            ps.setLong(1, bookId);
            ps.setInt(2, c.index());
            ps.setString(3, chapterTitle(c));
            ps.setString(4, c.text());
        });
    }

    public List<ChapterInfoDto> listChapters(long bookId) {
        return jdbc.query(
                "SELECT chapter_index, chapter_title FROM book_chapters WHERE book_id = ? ORDER BY chapter_index",
                (rs, n) -> new ChapterInfoDto(rs.getInt("chapter_index"), rs.getString("chapter_title")),
                bookId);
    }

    public Optional<ChapterTextDto> findChapter(long bookId, int chapterIndex) {
        return jdbc.query(
                "SELECT chapter_index, chapter_title, content FROM book_chapters WHERE book_id = ? AND chapter_index = ?",
                (rs, n) -> new ChapterTextDto(rs.getInt("chapter_index"), rs.getString("chapter_title"),
                        rs.getString("content")),
                bookId, chapterIndex).stream().findFirst();
    }

    public void deleteBook(long bookId) {
        jdbc.update("DELETE FROM rag_books WHERE id = ?", bookId);
    }

    private static String chapterTitle(Chapter c) {
        String t = c.title() == null || c.title().isBlank() ? "Часть " + (c.index() + 1) : c.title();
        return t.length() > 500 ? t.substring(0, 500) : t;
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

    public Optional<VectorStateDto> vectorState(long bookId) {
        return jdbc.query("SELECT vector_status, vector_error FROM rag_books WHERE id = ?",
                (rs, n) -> new VectorStateDto(rs.getString("vector_status"), rs.getString("vector_error")),
                bookId).stream().findFirst();
    }

    public boolean tryStartVectorization(long bookId) {
        return jdbc.update("""
                UPDATE rag_books SET vector_status = 'PROCESSING', vector_error = NULL
                WHERE id = ? AND status = 'READY' AND vector_status IN ('NONE', 'FAILED')
                """, bookId) == 1;
    }

    public void markVectorsReady(long bookId) {
        jdbc.update("UPDATE rag_books SET vector_status = 'READY', vector_error = NULL WHERE id = ?", bookId);
    }

    public void markVectorsFailed(long bookId, String message) {
        jdbc.update("UPDATE rag_books SET vector_status = 'FAILED', vector_error = ? WHERE id = ?",
                message, bookId);
    }

    public List<ChunkRow> findChunksForEmbedding(long bookId) {
        return jdbc.query("""
                SELECT chapter_index, chunk_index, content FROM book_chunks
                WHERE book_id = ? ORDER BY chapter_index, chunk_index
                """,
                (rs, n) -> new ChunkRow(rs.getInt("chapter_index"), rs.getInt("chunk_index"), rs.getString("content")),
                bookId);
    }

    @Transactional
    public void saveEmbeddingRows(long bookId, List<ChunkRow> rows, List<float[]> vectors, String model) {
        if (rows.size() != vectors.size()) {
            throw new IllegalArgumentException("Число векторов не равно числу фрагментов");
        }
        List<Object[]> batch = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            ChunkRow r = rows.get(i);
            batch.add(new Object[]{toVectorLiteral(vectors.get(i)), model, bookId, r.chapterIndex(), r.chunkIndex()});
        }
        jdbc.batchUpdate("""
                UPDATE book_chunks SET embedding = ?::vector, embedding_model = ?
                WHERE book_id = ? AND chapter_index = ? AND chunk_index = ?
                """, batch);
    }

    private static final RowMapper<SearchHitDto> HIT_MAPPER = (rs, rowNum) -> new SearchHitDto(
            rs.getInt("chapter_index"),
            rs.getInt("chunk_index"),
            rs.getString("chapter_title"),
            rs.getString("content"),
            rs.getDouble("score"));

    @Transactional
    public void saveEmbeddings(long bookId, List<Chunk> chunks, List<float[]> vectors, String model) {
        if (chunks.size() != vectors.size()) {
            throw new IllegalArgumentException("Число векторов не равно числу фрагментов");
        }
        List<Object[]> batch = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            batch.add(new Object[]{toVectorLiteral(vectors.get(i)), model, bookId, c.chapterIndex(), c.chunkIndex()});
        }
        jdbc.batchUpdate("""
                UPDATE book_chunks SET embedding = ?::vector, embedding_model = ?
                WHERE book_id = ? AND chapter_index = ? AND chunk_index = ?
                """, batch);
    }

    public List<SearchHitDto> searchByEmbedding(long bookId, float[] queryVector, String model,
                                                Integer maxChapterIndex, int limit) {
        String vector = toVectorLiteral(queryVector);
        String chapterFilter = maxChapterIndex == null ? "" : "AND chapter_index <= ? ";
        String sql = """
                SELECT chapter_index, chunk_index, chapter_title, content,
                       1 - (embedding <=> ?::vector) AS score
                FROM book_chunks
                WHERE book_id = ?
                  AND embedding_model = ?
                  AND embedding IS NOT NULL
                """ + chapterFilter + """
                ORDER BY embedding <=> ?::vector
                LIMIT ?
                """;

        List<Object> args = new ArrayList<>();
        args.add(vector);
        args.add(bookId);
        args.add(model);
        if (maxChapterIndex != null) {
            args.add(maxChapterIndex);
        }
        args.add(vector);
        args.add(limit);
        return jdbc.query(sql, HIT_MAPPER, args.toArray());
    }

    private static String toVectorLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }

    public List<SearchHitDto> searchByKeywords(long bookId, String tsQuery, Integer maxChapterIndex, int limit) {
        String chapterFilter = maxChapterIndex == null ? "" : "AND chapter_index <= ? ";
        String sql = """
                SELECT chapter_index, chunk_index, chapter_title, content,
                       ts_rank_cd(to_tsvector('russian', content), q) AS score
                FROM book_chunks, to_tsquery('russian', ?) q
                WHERE book_id = ?
                """ + chapterFilter + """
                  AND to_tsvector('russian', content) @@ q
                ORDER BY score DESC
                LIMIT ?
                """;

        List<Object> args = new ArrayList<>();
        args.add(tsQuery);
        args.add(bookId);
        if (maxChapterIndex != null) {
            args.add(maxChapterIndex);
        }
        args.add(limit);
        return jdbc.query(sql, HIT_MAPPER, args.toArray());
    }
}