package com.fyal.bookhub.rag.internal.ingestion;

import com.fyal.bookhub.rag.internal.model.Chapter;
import com.fyal.bookhub.rag.internal.model.Chunk;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
class TextChunker {

    static final int MAX_CHARS = 1000;
    static final int OVERLAP_CHARS = 150;

    List<Chunk> split(Chapter chapter) {
        List<String> pieces = new ArrayList<>();
        for (String paragraph : chapter.text().split("\\n{2,}")) { //разбор на параграфы
            String p = paragraph.strip();
            if (p.isEmpty()) {
                continue;
            }
            if (p.length() <= MAX_CHARS) {
                pieces.add(p);
            } else {
                pieces.addAll(splitLong(p));
            }
        }

        List<Chunk> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String piece : pieces) {
            if (current.length() > 0 && current.length() + 2 + piece.length() > MAX_CHARS) {
                String done = current.toString();
                chunks.add(new Chunk(chapter.index(), chunks.size(), chapter.title(), done));
                current = new StringBuilder(tail(done));
            }
            if (current.length() > 0) {
                current.append("\n\n");
            }
            current.append(piece);
        }
        if (current.length() > 0) {
            chunks.add(new Chunk(chapter.index(), chunks.size(), chapter.title(), current.toString()));
        }
        return chunks;
    }


    private String tail(String s) {
        if (s.length() <= OVERLAP_CHARS) {
            return s;
        }
        String t = s.substring(s.length() - OVERLAP_CHARS);
        int space = t.indexOf(' ');
        return space >= 0 ? t.substring(space + 1) : t;
    }


    private List<String> splitLong(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?…])\\s+")) {
            while (sentence.length() > MAX_CHARS) {
                int cut = sentence.lastIndexOf(' ', MAX_CHARS);
                if (cut <= 0) {
                    cut = MAX_CHARS;
                }
                if (current.length() > 0) {
                    out.add(current.toString());
                    current.setLength(0);
                }
                out.add(sentence.substring(0, cut).strip());
                sentence = sentence.substring(cut).strip();
            }
            if (current.length() > 0 && current.length() + 1 + sentence.length() > MAX_CHARS) {
                out.add(current.toString());
                current.setLength(0);
            }
            if (current.length() > 0) {
                current.append(' ');
            }
            current.append(sentence);
        }
        if (current.length() > 0) {
            out.add(current.toString());
        }
        return out;
    }
}