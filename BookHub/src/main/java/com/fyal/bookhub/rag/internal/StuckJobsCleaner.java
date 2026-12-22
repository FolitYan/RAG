package com.fyal.bookhub.rag.internal;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class StuckJobsCleaner {

    private final JdbcTemplate jdbc;

    StuckJobsCleaner(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    void reset() {
        jdbc.update("UPDATE rag_books SET vector_status = 'NONE' WHERE vector_status = 'PROCESSING'");
        jdbc.update("""
                UPDATE rag_books
                SET status = 'FAILED',
                    error_message = 'Обработка прервана перезапуском сервера. Нажми «Переотправить».'
                WHERE status = 'PROCESSING'
                """);
    }
}
