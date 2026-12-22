package com.fyal.bookhub.catalog;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;


final class CoverExtractor {

    record Meta(byte[] cover, String author) {
        static final Meta EMPTY = new Meta(null, null);
    }

    private static final Logger log = LoggerFactory.getLogger(CoverExtractor.class);

    private static final int MAX_WIDTH = 400;
    private static final int MAX_IMAGE_BYTES = 20 * 1024 * 1024;
    private static final int MAX_FB2_BYTES = 120 * 1024 * 1024;
    private static final int HEAD_BYTES = 256 * 1024;

    private static final Pattern COVERPAGE =
            Pattern.compile("<coverpage>.*?href\\s*=\\s*[\"']#?([^\"']+)[\"']", Pattern.DOTALL);
    private static final Pattern BINARY = Pattern.compile("<binary\\s([^>]*)>(.*?)</binary>", Pattern.DOTALL);
    private static final Pattern XML_ENCODING = Pattern.compile("encoding\\s*=\\s*[\"']([A-Za-z0-9_\\-]+)[\"']");
    private static final Pattern TITLE_INFO = Pattern.compile("<title-info>(.*?)</title-info>", Pattern.DOTALL);
    private static final Pattern AUTHOR = Pattern.compile("<author>(.*?)</author>", Pattern.DOTALL);

    static {
        System.setProperty("java.awt.headless", "true");
    }

    private CoverExtractor() {
    }

    static Meta extract(String fileName, byte[] content) {
        if (fileName == null || content == null || content.length == 0) {
            return Meta.EMPTY;
        }
        String name = fileName.toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".pdf")) {
                return fromPdf(content);
            }
            if (name.endsWith(".epub")) {
                return fromEpub(content);
            }
            if (name.endsWith(".fb2") || name.endsWith(".zip")) {
                return fromFb2(content, name.endsWith(".zip"));
            }
        } catch (Exception | LinkageError e) {
            log.warn("Не удалось прочитать метаданные {}: {}", fileName, e.toString());
        }
        return Meta.EMPTY;
    }

    private static Meta fromPdf(byte[] data) throws IOException {
        try (PDDocument doc = Loader.loadPDF(data)) {
            PDDocumentInformation info = doc.getDocumentInformation();
            String author = clean(info == null ? null : info.getAuthor());
            byte[] cover = null;
            try {
                if (doc.getNumberOfPages() > 0) {
                    cover = toJpeg(new PDFRenderer(doc).renderImageWithDPI(0, 60, ImageType.RGB));
                }
            } catch (Exception | LinkageError e) {
                log.debug("Обложка PDF не получена: {}", e.toString());
            }
            return new Meta(cover, author);
        }
    }

    private static Meta fromEpub(byte[] epub) throws IOException {
        byte[] container = readEntry(epub, "META-INF/container.xml");
        if (container == null) {
            return Meta.EMPTY;
        }
        Element rootfile = xml(container).selectFirst("rootfile");
        if (rootfile == null) {
            return Meta.EMPTY;
        }
        String opfPath = rootfile.attr("full-path");
        byte[] opf = readEntry(epub, opfPath);
        if (opf == null) {
            return Meta.EMPTY;
        }
        Document doc = xml(opf);
        String author = epubAuthor(doc);

        byte[] cover = null;
        try {
            Element item = findCoverItem(doc);
            if (item != null) {
                byte[] raw = readEntry(epub, resolve(opfPath, item.attr("href")));
                cover = rawToJpeg(raw);
            }
        } catch (Exception | LinkageError e) {
            log.debug("Обложка EPUB не получена: {}", e.toString());
        }
        return new Meta(cover, author);
    }

    private static String epubAuthor(Document opf) {
        List<String> names = new ArrayList<>();
        for (Element e : opf.getAllElements()) {
            String tag = e.tagName();
            if (tag.equals("creator") || tag.endsWith(":creator")) {
                String value = clean(e.text());
                if (value != null && !names.contains(value)) {
                    names.add(value);
                }
            }
        }
        return clean(String.join(", ", names.subList(0, Math.min(3, names.size()))));
    }

    private static Element findCoverItem(Document opf) {
        Element meta = opf.selectFirst("meta[name=cover]");
        if (meta != null) {
            String id = meta.attr("content");
            for (Element item : opf.select("item")) {
                if (item.attr("id").equals(id) && isImage(item)) {
                    return item;
                }
            }
        }
        for (Element item : opf.select("item")) {
            if (isImage(item) && (" " + item.attr("properties") + " ").contains(" cover-image ")) {
                return item;
            }
        }
        for (Element item : opf.select("item")) {
            String key = (item.attr("id") + " " + item.attr("href")).toLowerCase(Locale.ROOT);
            if (isImage(item) && key.contains("cover")) {
                return item;
            }
        }
        return null;
    }

    private static boolean isImage(Element item) {
        return item.attr("media-type").startsWith("image/");
    }

    /** Путь картинки относительно файла .opf -> полный путь внутри архива. */
    private static String resolve(String opfPath, String href) {
        try {
            URI base = URI.create(opfPath.replace(" ", "%20"));
            return base.resolve(href.replace(" ", "%20")).normalize().getPath();
        } catch (IllegalArgumentException e) {
            return href;
        }
    }

    private static Document xml(byte[] data) {
        return Jsoup.parse(new String(data, StandardCharsets.UTF_8), "", Parser.xmlParser());
    }

    private static byte[] readEntry(byte[] zip, String name) throws IOException {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().replace('\\', '/').equals(name)) {
                    return in.readNBytes(MAX_IMAGE_BYTES);
                }
            }
        }
        return null;
    }

    private static Meta fromFb2(byte[] data, boolean zipped) throws IOException {
        byte[] fb2 = zipped ? firstFb2FromZip(data) : data;
        if (fb2 == null) {
            return Meta.EMPTY;
        }
        String head = new String(fb2, 0, Math.min(fb2.length, HEAD_BYTES), detectCharset(fb2));
        String author = fb2Author(head);

        byte[] cover = null;
        try {
            cover = rawToJpeg(fb2CoverBytes(fb2));
        } catch (Exception | LinkageError e) {
            log.debug("Обложка FB2 не получена: {}", e.toString());
        }
        return new Meta(cover, author);
    }

    private static Charset detectCharset(byte[] fb2) {
        String start = new String(fb2, 0, Math.min(fb2.length, 200), StandardCharsets.ISO_8859_1);
        Matcher m = XML_ENCODING.matcher(start);
        if (m.find()) {
            try {
                return Charset.forName(m.group(1));
            } catch (Exception ignored) {
            }
        }
        return StandardCharsets.UTF_8;
    }

    private static String fb2Author(String head) {
        Matcher info = TITLE_INFO.matcher(head);
        if (!info.find()) {
            return null;
        }
        List<String> names = new ArrayList<>();
        Matcher authors = AUTHOR.matcher(info.group(1));
        while (authors.find() && names.size() < 3) {
            String block = authors.group(1);
            List<String> parts = new ArrayList<>();
            for (String tag : new String[]{"first-name", "middle-name", "last-name"}) {
                String part = tagText(block, tag);
                if (part != null) {
                    parts.add(part);
                }
            }
            String name = parts.isEmpty() ? tagText(block, "nickname") : String.join(" ", parts);
            if (name != null && !names.contains(name)) {
                names.add(name);
            }
        }
        return clean(String.join(", ", names));
    }

    private static String tagText(String block, String tag) {
        Matcher m = Pattern.compile("<" + tag + "[^>]*>(.*?)</" + tag + ">", Pattern.DOTALL).matcher(block);
        if (!m.find()) {
            return null;
        }
        String text = m.group(1)
                .replace("&amp;", "&").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">");
        return clean(text);
    }

    private static byte[] fb2CoverBytes(byte[] fb2) {
        String text = new String(fb2, StandardCharsets.ISO_8859_1);
        Matcher cover = COVERPAGE.matcher(text);
        if (!cover.find()) {
            return null;
        }
        String id = cover.group(1);
        Matcher binary = BINARY.matcher(text);
        while (binary.find()) {
            if (id.equals(attr(binary.group(1), "id"))) {
                return Base64.getMimeDecoder().decode(binary.group(2));
            }
        }
        return null;
    }

    private static String attr(String attrs, String name) {
        Matcher m = Pattern.compile("(?:^|\\s)" + Pattern.quote(name) + "\\s*=\\s*[\"']([^\"']*)[\"']").matcher(attrs);
        return m.find() ? m.group(1) : null;
    }

    private static byte[] firstFb2FromZip(byte[] zip) throws IOException {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".fb2")) {
                    return in.readNBytes(MAX_FB2_BYTES);
                }
            }
        }
        return null;
    }


    private static String clean(String s) {
        if (s == null) {
            return null;
        }
        String value = s.replaceAll("\\s+", " ").trim();
        if (value.isEmpty()) {
            return null;
        }
        return value.length() > 300 ? value.substring(0, 300) : value;
    }

    private static byte[] rawToJpeg(byte[] raw) throws IOException {
        if (raw == null) {
            return null;
        }
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(raw));
        return image == null ? null : toJpeg(image);
    }

    private static byte[] toJpeg(BufferedImage src) throws IOException {
        double scale = Math.min(1.0, MAX_WIDTH / (double) src.getWidth());
        int width = Math.max(1, (int) Math.round(src.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(src.getHeight() * scale));

        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "jpg", bytes);
        return bytes.toByteArray();
    }
}
