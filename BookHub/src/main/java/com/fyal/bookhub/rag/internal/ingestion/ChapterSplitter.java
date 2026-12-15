package com.fyal.bookhub.rag.internal.ingestion;

import com.fyal.bookhub.rag.internal.model.Chapter;

import java.util.ArrayList;
import java.util.List;

//пока не использую
final class ChapterSplitter {

    static final int MAX_CHARS = 15_000;

    private ChapterSplitter() {
    }

    static List<Chapter> split(List<Chapter> chapters) {
        List<Chapter> result = new ArrayList<>();
        for (Chapter chapter : chapters) {
            if (chapter.text().length() <= MAX_CHARS) {
                result.add(new Chapter(result.size(), chapter.title(), chapter.text()));
                continue;
            }
            List<String> parts = splitText(chapter.text());
            for (int i = 0; i < parts.size(); i++) {
                String title = parts.size() == 1 ? chapter.title() : chapter.title() + " (часть " + (i + 1) + ")";
                result.add(new Chapter(result.size(), title, parts.get(i)));
            }
        }
        return result;
    }

    private static List<String> splitText(String text) {
        int partsCount = (int) Math.ceil(text.length() / (double) MAX_CHARS);
        int target = (int) (text.length() / (double) partsCount * 1.1) + 1;

        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : text.split("\n\n")) {
            if (current.length() > 0 && current.length() + paragraph.length() > target) {
                parts.add(current.toString());
                current.setLength(0);
            }
            if (current.length() > 0) {
                current.append("\n\n");
            }
            current.append(paragraph);
        }
        if (current.length() > 0) {
            parts.add(current.toString());
        }
        return parts;
    }
}