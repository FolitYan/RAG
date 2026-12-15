package com.fyal.bookhub.rag.internal.ingestion.parser;

import com.fyal.bookhub.rag.internal.model.Chapter;
import com.fyal.bookhub.rag.internal.model.ParsedBook;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Component
class Fb2Parser implements BookParser {

    private static final long MAX_UNPACKED_BYTES = 100L * 1024 * 1024;
    private static final int MIN_CHAPTER_CHARS = 200;
    private static final int MAX_TITLE_CHARS = 200;
    private static final Pattern XML_ENCODING =
            Pattern.compile("encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)[\"']");

    @Override
    public boolean supports(String fileName) {
        if (fileName == null) {
            return false;
        }
        String name = fileName.toLowerCase(Locale.ROOT);
        return name.endsWith(".fb2") || name.endsWith(".fb2.zip");
    }

    @Override
    public ParsedBook parse(byte[] content, String fileName) {
        byte[] xml = fileName.toLowerCase(Locale.ROOT).endsWith(".zip") ? unzipFb2(content) : content;
        Document doc = Jsoup.parse(decode(xml), "", Parser.xmlParser());
        if (doc.selectFirst("FictionBook") == null) {
            throw new BookParseException("Это не FB2: не найден корневой элемент FictionBook");
        }

        Element titleEl = doc.selectFirst("title-info > book-title");
        String title = (titleEl != null && !titleEl.text().isBlank())
                ? titleEl.text().strip()
                : stripExtension(fileName);

        List<Chapter> chapters = new ArrayList<>();
        Element mainBody = null;
        for (Element body : doc.select("FictionBook > body")) {
            String name = body.attr("name");
            if (name.equals("notes") || name.equals("comments")) {
                continue;
            }
            if (mainBody == null) {
                mainBody = body;
            }
            for (Element child : body.children()) {
                if (child.tagName().equals("section")) {
                    collect(child, chapters);
                }
            }
        }

        if (chapters.isEmpty() && mainBody != null) {
            String all = mainBody.text().strip();
            if (all.length() >= MIN_CHAPTER_CHARS) {
                chapters.add(new Chapter(0, "Текст книги", all));
            }
        }
        if (chapters.isEmpty()) {
            throw new BookParseException("В FB2 не найдено текста глав");
        }
        return new ParsedBook(title, chapters);
    }

    private void collect(Element section, List<Chapter> out) {
        String title = titleOf(section);
        String own = ownText(section);

        List<Element> subsections = section.children().stream()
                .filter(c -> c.tagName().equals("section"))
                .toList();

        if (own.length() >= MIN_CHAPTER_CHARS) {
            out.add(new Chapter(out.size(), title != null ? title : "Глава " + (out.size() + 1), own));
        }
        for (Element sub : subsections) {
            collect(sub, out);
        }
    }

    private String titleOf(Element section) {
        for (Element child : section.children()) {
            if (child.tagName().equals("title")) {
                String t = child.text().replaceAll("\\s+", " ").strip();
                return (!t.isEmpty() && t.length() <= MAX_TITLE_CHARS) ? t : null;
            }
        }
        return null;
    }

    private String ownText(Element section) {
        List<String> parts = new ArrayList<>();
        for (Element child : section.children()) {
            String tag = child.tagName();
            if (tag.equals("section") || tag.equals("title") || tag.equals("image")) {
                continue;
            }
            String text;
            if (tag.equals("poem")) {
                text = child.select("v").stream()
                        .map(v -> v.text().strip())
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.joining("\n"));
            } else {
                text = child.text().strip();
            }
            if (!text.isEmpty()) {
                parts.add(text);
            }
        }
        return String.join("\n\n", parts);
    }

    private String decode(byte[] bytes) {
        Charset charset = StandardCharsets.UTF_8;
        String head = new String(bytes, 0, Math.min(bytes.length, 200), StandardCharsets.ISO_8859_1);
        Matcher m = XML_ENCODING.matcher(head);
        if (m.find()) {
            try {
                charset = Charset.forName(m.group(1));
            } catch (IllegalArgumentException ignored) {
            }
        }
        String text = new String(bytes, charset);
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private byte[] unzipFb2(byte[] content) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".fb2")) {
                    byte[] data = zip.readNBytes((int) MAX_UNPACKED_BYTES + 1);
                    if (data.length > MAX_UNPACKED_BYTES) {
                        throw new BookParseException("FB2 слишком большой после распаковки");
                    }
                    return data;
                }
            }
        } catch (IOException e) {
            throw new BookParseException("Не удалось прочитать архив FB2", e);
        }
        throw new BookParseException("В архиве нет файла .fb2");
    }

    private String stripExtension(String fileName) {
        String name = fileName;
        if (name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            name = name.substring(0, name.length() - 4);
        }
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}