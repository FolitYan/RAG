package com.fyal.bookhub.rag.internal.ingestion.parser;

import com.fyal.bookhub.rag.internal.model.Chapter;
import com.fyal.bookhub.rag.internal.model.ParsedBook;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Component
class PdfParser implements BookParser {

    private static final int MIN_CHAPTER_CHARS = 200;
    private static final int PAGES_PER_GROUP = 10;
    private static final int MIN_HEADINGS = 3;
    private static final Pattern HEADING = Pattern.compile(
            "(?iu)^\\s*(?:(?:глава|chapter|часть|part)\\s+(?:\\d{1,3}|[ivxlc]{1,8})\\b.{0,80}"
                    + "|пролог|эпилог|prologue|epilogue)\\s*$");
    private static final Pattern HYPHEN_BREAK = Pattern.compile("(\\p{L})-\\n(\\p{Ll})");

    private record Mark(String title, int page) {
    }

    @Override
    public boolean supports(String fileName) {
        return fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".pdf");
    }

    @Override
    public ParsedBook parse(byte[] content, String fileName) {
        try (PDDocument doc = Loader.loadPDF(content)) {
            int pageCount = doc.getNumberOfPages();
            if (pageCount == 0) {
                throw new BookParseException("В PDF нет страниц");
            }
            List<String> pages = extractPages(doc, pageCount);
            if (pages.stream().allMatch(String::isBlank)) {
                throw new BookParseException("В PDF нет текстового слоя (похоже на скан): OCR не поддерживается");
            }

            List<Chapter> chapters = byOutline(doc, pages);
            if (chapters.size() < 2) {
                chapters = byHeadings(pages);
            }
            if (chapters.size() < 2) {
                chapters = byPageGroups(pages);
            }
            if (chapters.isEmpty()) {
                throw new BookParseException("В PDF не найдено текста глав");
            }
            return new ParsedBook(bookTitle(doc, fileName), chapters);
        } catch (InvalidPasswordException e) {
            throw new BookParseException("PDF защищён паролем", e);
        } catch (IOException e) {
            throw new BookParseException("Не удалось прочитать файл как PDF", e);
        }
    }

    private List<String> extractPages(PDDocument doc, int pageCount) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        List<String> pages = new ArrayList<>(pageCount);
        for (int i = 1; i <= pageCount; i++) {
            stripper.setStartPage(i);
            stripper.setEndPage(i);
            pages.add(stripper.getText(doc));
        }
        return pages;
    }

    private List<Chapter> byOutline(PDDocument doc, List<String> pages) {
        PDDocumentOutline outline = doc.getDocumentCatalog().getDocumentOutline();
        if (outline == null) {
            return List.of();
        }
        List<Mark> marks = new ArrayList<>();
        collectMarks(doc, outline, 1, 1, marks);
        if (marks.size() < 3) {
            marks.clear();
            collectMarks(doc, outline, 1, 2, marks);
        }
        marks.sort(Comparator.comparingInt(Mark::page));

        List<Mark> unique = new ArrayList<>();
        for (Mark mark : marks) {
            if (unique.isEmpty() || unique.get(unique.size() - 1).page() != mark.page()) {
                unique.add(mark);
            }
        }
        if (unique.size() < 2) {
            return List.of();
        }

        List<Chapter> chapters = new ArrayList<>();
        if (unique.get(0).page() > 0) {
            addChapter(chapters, "Начало", String.join("\n", pages.subList(0, unique.get(0).page())));
        }
        for (int i = 0; i < unique.size(); i++) {
            int start = unique.get(i).page();
            int end = (i + 1 < unique.size()) ? unique.get(i + 1).page() : pages.size();
            addChapter(chapters, unique.get(i).title(), String.join("\n", pages.subList(start, end)));
        }
        return chapters;
    }

    private void collectMarks(PDDocument doc, PDOutlineNode node, int depth, int maxDepth, List<Mark> out) {
        for (PDOutlineItem item = node.getFirstChild(); item != null; item = item.getNextSibling()) {
            int page = pageOf(doc, item);
            if (page >= 0) {
                String title = item.getTitle() == null ? null : item.getTitle().replaceAll("\\s+", " ").strip();
                out.add(new Mark(title, page));
            }
            if (depth < maxDepth) {
                collectMarks(doc, item, depth + 1, maxDepth, out);
            }
        }
    }

    private int pageOf(PDDocument doc, PDOutlineItem item) {
        try {
            PDPage page = item.findDestinationPage(doc);
            return page == null ? -1 : doc.getPages().indexOf(page);
        } catch (IOException e) {
            return -1;
        }
    }

    private List<Chapter> byHeadings(List<String> pages) {
        List<String> titles = new ArrayList<>();
        List<StringBuilder> bodies = new ArrayList<>();
        StringBuilder preamble = new StringBuilder();
        StringBuilder current = preamble;
        String currentTitle = null;

        for (String line : String.join("\n", pages).split("\\R")) {
            if (HEADING.matcher(line).matches()) {
                String heading = line.strip();
                if (currentTitle != null && currentTitle.equalsIgnoreCase(heading)) {
                    continue;
                }
                currentTitle = heading;
                titles.add(heading);
                current = new StringBuilder();
                bodies.add(current);
            } else {
                current.append(line).append('\n');
            }
        }
        if (titles.size() < MIN_HEADINGS) {
            return List.of();
        }

        List<Chapter> chapters = new ArrayList<>();
        addChapter(chapters, "Начало", preamble.toString());
        for (int i = 0; i < titles.size(); i++) {
            addChapter(chapters, titles.get(i), bodies.get(i).toString());
        }
        return chapters;
    }

    private List<Chapter> byPageGroups(List<String> pages) {
        List<Chapter> chapters = new ArrayList<>();
        for (int from = 0; from < pages.size(); from += PAGES_PER_GROUP) {
            int to = Math.min(from + PAGES_PER_GROUP, pages.size());
            addChapter(chapters, "Страницы " + (from + 1) + "–" + to,
                    String.join("\n", pages.subList(from, to)));
        }
        return chapters;
    }

    private void addChapter(List<Chapter> out, String title, String rawText) {
        String text = normalize(rawText);
        if (text.length() >= MIN_CHAPTER_CHARS) {
            String finalTitle = (title == null || title.isBlank()) ? "Глава " + (out.size() + 1) : title;
            out.add(new Chapter(out.size(), finalTitle, text));
        }
    }

    private String normalize(String raw) {
        String text = HYPHEN_BREAK.matcher(raw.replace("\r", "")).replaceAll("$1$2");
        List<String> paragraphs = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : text.split("\n")) {
            String l = line.strip();
            if (l.isEmpty()) {
                flush(paragraphs, current);
                continue;
            }
            if (current.length() > 0 && endsSentence(current) && startsParagraph(l)) {
                flush(paragraphs, current);
            }
            if (current.length() > 0) {
                current.append(' ');
            }
            current.append(l);
        }
        flush(paragraphs, current);
        return String.join("\n\n", paragraphs);
    }

    private void flush(List<String> paragraphs, StringBuilder current) {
        if (current.length() > 0) {
            paragraphs.add(current.toString());
            current.setLength(0);
        }
    }

    private boolean endsSentence(StringBuilder s) {
        return ".!?…»\"”)".indexOf(s.charAt(s.length() - 1)) >= 0;
    }

    private boolean startsParagraph(String line) {
        return Character.isUpperCase(line.codePointAt(0)) || "—–-«\"".indexOf(line.charAt(0)) >= 0;
    }

    private String bookTitle(PDDocument doc, String fileName) {
        String title = doc.getDocumentInformation() == null ? null : doc.getDocumentInformation().getTitle();
        if (title != null && !title.isBlank()) {
            return title.strip();
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}