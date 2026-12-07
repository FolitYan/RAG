package com.fyal.bookhub.rag.internal.ingestion.parser;

import com.fyal.bookhub.rag.internal.model.Chapter;
import com.fyal.bookhub.rag.internal.model.ParsedBook;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Простой текстовый файл. Главы ищем по строкам вида "Глава 5" / "Chapter 3". */
@Component
class TxtParser implements BookParser {

    private static final Pattern HEADING = Pattern.compile(
            "^\\s*(глава|часть|chapter|part)\\s+(\\d+|[ivxlcdm]+)\\b.*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final int PSEUDO_CHAPTER_CHARS = 15_000;

    @Override
    public boolean supports(String fileName) {
        return fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".txt");
    }

    @Override
    public ParsedBook parse(byte[] content, String fileName) {
        String text = decode(content);
        List<String> lines = text.lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
        if (lines.isEmpty()) {
            throw new BookParseException("Текстовый файл пуст");
        }

        List<Chapter> chapters = splitByHeadings(lines);
        if (chapters.size() < 2) {
            chapters = splitBySize(lines);
        }
        int dot = fileName.lastIndexOf('.');
        String title = dot > 0 ? fileName.substring(0, dot) : fileName;
        return new ParsedBook(title, chapters);
    }

    private List<Chapter> splitByHeadings(List<String> lines) {
        List<Chapter> chapters = new ArrayList<>();
        String currentTitle = null;
        List<String> current = new ArrayList<>();
        for (String line : lines) {
            if (line.length() <= 100 && HEADING.matcher(line).matches()) {
                addChapter(chapters, currentTitle, current);
                currentTitle = line;
                current = new ArrayList<>();
            } else {
                current.add(line);
            }
        }
        addChapter(chapters, currentTitle, current);
        return chapters;
    }

    private void addChapter(List<Chapter> chapters, String title, List<String> paragraphs) {
        if (paragraphs.isEmpty()) {
            return;
        }
        int index = chapters.size();
        String t = title != null ? title : "Начало";
        chapters.add(new Chapter(index, t, String.join("\n\n", paragraphs)));
    }

    private List<Chapter> splitBySize(List<String> lines) {
        List<Chapter> chapters = new ArrayList<>();
        List<String> current = new ArrayList<>();
        int size = 0;
        for (String line : lines) {
            current.add(line);
            size += line.length();
            if (size >= PSEUDO_CHAPTER_CHARS) {
                addChapter(chapters, "Часть " + (chapters.size() + 1), current);
                current = new ArrayList<>();
                size = 0;
            }
        }
        addChapter(chapters, "Часть " + (chapters.size() + 1), current);
        return chapters;
    }


    private String decode(byte[] bytes) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            text = new String(bytes, Charset.forName("windows-1251"));
        }
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }
}