package com.fyal.bookhub.rag.internal;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Component
class EpubParser implements BookParser {


    private static final long MAX_UNPACKED_BYTES = 200L * 1024 * 1024;

    private static final int MIN_CHAPTER_CHARS = 200;
    private static final String BLOCKS = "h1, h2, h3, h4, h5, h6, p, li, pre, div";

    @Override
    public boolean supports(String fileName) {
        return fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".epub");
    }

    @Override
    public ParsedBook parse(byte[] content, String fileName) {
        Map<String, byte[]> files = unzip(content);

        String opfPath = findOpfPath(files);
        byte[] opfBytes = files.get(opfPath);
        if (opfBytes == null) {
            throw new BookParseException("В EPUB не найден файл " + opfPath);
        }
        Document opf = xml(opfBytes);

        Element titleEl = opf.selectFirst("dc|title");
        String title = (titleEl != null && !titleEl.text().isBlank()) ? titleEl.text().strip() : stripExtension(fileName);

        Map<String, Element> manifest = new HashMap<>();
        for (Element item : opf.select("manifest > item")) {
            manifest.put(item.attr("id"), item);
        }

        List<Chapter> chapters = new ArrayList<>();
        for (Element itemref : opf.select("spine > itemref")) {
            if ("no".equalsIgnoreCase(itemref.attr("linear"))) {
                continue;
            }
            Element item = manifest.get(itemref.attr("idref"));
            if (item == null || !item.attr("media-type").contains("html")
                    || item.attr("properties").contains("nav")) {
                continue;
            }
            byte[] html = files.get(resolve(opfPath, item.attr("href")));
            if (html == null) {
                continue;
            }
            int index = chapters.size();
            Chapter chapter = extractChapter(html, index);
            if (chapter.text().length() >= MIN_CHAPTER_CHARS) {
                chapters.add(chapter);
            }
        }
        if (chapters.isEmpty()) {
            throw new BookParseException("В EPUB не найдено текста глав");
        }
        return new ParsedBook(title, chapters);
    }

    private Chapter extractChapter(byte[] html, int index) {
        Document doc = Jsoup.parse(new String(html, StandardCharsets.UTF_8));
        doc.select("script, style").remove();
        Element body = doc.body();

        List<String> paragraphs = new ArrayList<>();
        for (Element el : body.select(BLOCKS)) {

            boolean hasBlockChild = el.children().stream().anyMatch(c -> c.selectFirst(BLOCKS) != null);
            if (hasBlockChild) {
                continue;
            }
            String text = el.text().strip();
            if (!text.isEmpty()) {
                paragraphs.add(text);
            }
        }
        String text = paragraphs.isEmpty() ? body.text().strip() : String.join("\n\n", paragraphs);

        Element heading = body.selectFirst("h1, h2, h3");
        String title = heading != null ? heading.text().strip() : doc.title().strip();
        if (title.isBlank()) {
            title = "Глава " + (index + 1);
        }
        if (title.length() > 500) {
            title = title.substring(0, 500);
        }
        return new Chapter(index, title, text);
    }

    private Map<String, byte[]> unzip(byte[] content) {
        Map<String, byte[]> files = new HashMap<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory() || !isTextEntry(entry.getName())) {
                    continue;
                }
                int budget = (int) Math.min(Integer.MAX_VALUE - 1, MAX_UNPACKED_BYTES - total + 1);
                byte[] data = zip.readNBytes(budget);
                total += data.length;
                if (total > MAX_UNPACKED_BYTES) {
                    throw new BookParseException("EPUB слишком большой после распаковки");
                }
                files.put(entry.getName(), data);
            }
        } catch (IOException e) {
            throw new BookParseException("Не удалось прочитать файл как EPUB (ZIP)", e);
        }
        return files;
    }

    private boolean isTextEntry(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".xhtml") || n.endsWith(".html") || n.endsWith(".htm")
                || n.endsWith(".opf") || n.endsWith(".xml");
    }

    private String findOpfPath(Map<String, byte[]> files) {
        byte[] container = files.get("META-INF/container.xml");
        if (container == null) {
            throw new BookParseException("Это не EPUB: нет META-INF/container.xml");
        }
        Element rootfile = xml(container).selectFirst("rootfile[full-path]");
        if (rootfile == null) {
            throw new BookParseException("В container.xml не указан файл .opf");
        }
        return rootfile.attr("full-path");
    }


    private Document xml(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        return Jsoup.parse(text, "", Parser.xmlParser());
    }


    private String resolve(String opfPath, String href) {
        String dir = opfPath.contains("/") ? opfPath.substring(0, opfPath.lastIndexOf('/') + 1) : "";
        String clean = href;
        int hash = clean.indexOf('#');
        if (hash >= 0) {
            clean = clean.substring(0, hash);
        }
        clean = URLDecoder.decode(clean.replace("+", "%2B"), StandardCharsets.UTF_8);

        Deque<String> parts = new ArrayDeque<>();
        for (String part : (dir + clean).split("/")) {
            if (part.isEmpty() || part.equals(".")) {
                continue;
            }
            if (part.equals("..")) {
                if (!parts.isEmpty()) {
                    parts.removeLast();
                }
            } else {
                parts.addLast(part);
            }
        }
        return String.join("/", parts);
    }

    private String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}