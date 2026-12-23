package com.khankiddo.learning.reading.parser;

import com.khankiddo.learning.config.ReadingProperties;
import com.khankiddo.learning.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 基于 JDK 原生 ZipInputStream + 安全 XML DOM 解析的 EPUB 解析器（兼容 EPUB 2 NCX 与 EPUB 3 Nav）。
 */
@Component
@RequiredArgsConstructor
public class EpubReadingParser implements ReadingDocumentParser {

    private static final long MAX_UNCOMPRESSED_BYTES = 40L * 1024 * 1024;
    private static final int MAX_SINGLE_ENTRY_BYTES = 10 * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 2000;

    private final ReadingProperties readingProperties;

    @Override
    public String format() {
        return "epub";
    }

    @Override
    public Set<String> supportedExtensions() {
        return Set.of("epub");
    }

    @Override
    public ParsedReadingDocument parse(InputStream inputStream, String filename) {
        Map<String, byte[]> entries = readZipEntries(inputStream);
        if (entries.isEmpty()) {
            throw new BadRequestException("EPUB 文件为空或格式无效");
        }

        String opfPath = locateOpfPath(entries);
        byte[] opfBytes = entries.get(opfPath);
        if (opfBytes == null) {
            throw new BadRequestException("未找到 EPUB 目录描述文件（OPF）");
        }

        OpfData opf = parseOpf(new String(opfBytes, StandardCharsets.UTF_8), opfPath);
        Map<String, String> tocTitles = extractTocTitles(entries, opf);

        List<ParsedReadingChapter> chapters = new ArrayList<>();
        int totalWords = 0;
        int maxChapters = Math.max(1, readingProperties.getMaxChapters());
        int maxChapterChars = Math.max(10_000, readingProperties.getMaxChapterChars());

        for (String itemId : opf.spineItemIds()) {
            if (chapters.size() >= maxChapters) {
                break;
            }
            ManifestItem item = opf.manifest().get(itemId);
            if (item == null || !isReadableHtmlMediaType(item.mediaType())) {
                continue;
            }
            String entryPath = resolveRelativePath(opf.baseDir(), item.href());
            byte[] contentBytes = findEntryBytes(entries, entryPath);
            if (contentBytes == null) {
                continue;
            }
            String rawHtml = new String(contentBytes, StandardCharsets.UTF_8);
            EpubHtmlSanitizer.SanitizedResult sanitized = EpubHtmlSanitizer.sanitize(rawHtml, maxChapterChars);
            if (sanitized.wordCount() <= 0 || !StringUtils.hasText(sanitized.html())) {
                continue;
            }

            int nextIndex = chapters.size() + 1;
            String chapterTitle = resolveChapterTitle(entryPath, tocTitles, sanitized.firstHeading(), nextIndex);
            chapters.add(new ParsedReadingChapter(chapterTitle, sanitized.html(), sanitized.wordCount()));
            totalWords += sanitized.wordCount();
        }

        if (chapters.isEmpty()) {
            throw new BadRequestException("未能从该 EPUB 中提取出可读英文正文");
        }

        String title = StringUtils.hasText(opf.title()) ? opf.title().trim() : stripExtension(filename);
        String author = StringUtils.hasText(opf.author()) ? opf.author().trim() : null;
        return new ParsedReadingDocument(title, author, format(), chapters, totalWords);
    }

    private Map<String, byte[]> readZipEntries(InputStream inputStream) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        long totalBytes = 0;
        try (ZipInputStream zis = new ZipInputStream(inputStream, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entries.size() >= MAX_ZIP_ENTRIES) {
                    throw new BadRequestException("EPUB 内部条目过多，无法解析");
                }
                if (entry.isDirectory()) {
                    continue;
                }
                String normalizedName = normalizeZipEntryName(entry.getName());
                if (normalizedName == null) {
                    throw new BadRequestException("EPUB 包含非法路径条目");
                }
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int read;
                while ((read = zis.read(chunk)) != -1) {
                    totalBytes += read;
                    if (totalBytes > MAX_UNCOMPRESSED_BYTES || buffer.size() + read > MAX_SINGLE_ENTRY_BYTES) {
                        throw new BadRequestException("EPUB 解压内容过大，超过安全限制");
                    }
                    buffer.write(chunk, 0, read);
                }
                entries.put(normalizedName, buffer.toByteArray());
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new BadRequestException("读取 EPUB 文件失败，请确认文件未损坏");
        }
        return entries;
    }

    static String normalizeZipEntryName(String rawName) {
        if (!StringUtils.hasText(rawName)) {
            return null;
        }
        String replaced = rawName.replace('\\', '/').trim();
        while (replaced.startsWith("/")) {
            replaced = replaced.substring(1);
        }
        if (replaced.isEmpty()) {
            return null;
        }
        String[] parts = replaced.split("/");
        List<String> stack = new ArrayList<>();
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part)) {
                continue;
            }
            if ("..".equals(part)) {
                return null;
            }
            stack.add(part);
        }
        return stack.isEmpty() ? null : String.join("/", stack);
    }

    private String locateOpfPath(Map<String, byte[]> entries) {
        byte[] containerBytes = findEntryBytes(entries, "META-INF/container.xml");
        if (containerBytes != null) {
            try {
                Document doc = EpubHtmlSanitizer.parseXmlSafely(new String(containerBytes, StandardCharsets.UTF_8));
                NodeList rootfiles = doc.getElementsByTagNameNS("*", "rootfile");
                if (rootfiles.getLength() == 0) {
                    rootfiles = doc.getElementsByTagName("rootfile");
                }
                if (rootfiles.getLength() > 0 && rootfiles.item(0) instanceof Element el) {
                    String fullPath = el.getAttribute("full-path");
                    if (StringUtils.hasText(fullPath)) {
                        String normalized = normalizeZipEntryName(fullPath);
                        if (normalized != null && entries.containsKey(normalized)) {
                            return normalized;
                        }
                    }
                }
            } catch (Exception ignored) {
                // 降级扫描首个 .opf
            }
        }
        return entries.keySet().stream()
                .filter(name -> name.toLowerCase(Locale.ROOT).endsWith(".opf"))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("无效的 EPUB：缺少 OPF 文件"));
    }

    private OpfData parseOpf(String opfXml, String opfPath) {
        try {
            Document doc = EpubHtmlSanitizer.parseXmlSafely(opfXml);
            String title = firstElementText(doc, "title");
            String author = firstElementText(doc, "creator");

            Map<String, ManifestItem> manifest = new LinkedHashMap<>();
            NodeList items = doc.getElementsByTagNameNS("*", "item");
            if (items.getLength() == 0) {
                items = doc.getElementsByTagName("item");
            }
            String navHref = null;
            String ncxHref = null;
            for (int i = 0; i < items.getLength(); i++) {
                if (!(items.item(i) instanceof Element el)) {
                    continue;
                }
                String id = el.getAttribute("id");
                String href = el.getAttribute("href");
                String mediaType = el.getAttribute("media-type");
                String props = el.getAttribute("properties");
                if (StringUtils.hasText(id) && StringUtils.hasText(href)) {
                    ManifestItem mItem = new ManifestItem(id, href, mediaType, props);
                    manifest.put(id, mItem);
                    if (props != null && props.contains("nav")) {
                        navHref = href;
                    }
                    if ("application/x-dtbncx+xml".equalsIgnoreCase(mediaType)) {
                        ncxHref = href;
                    }
                }
            }

            List<String> spineItemIds = new ArrayList<>();
            NodeList spineNodes = doc.getElementsByTagNameNS("*", "spine");
            if (spineNodes.getLength() == 0) {
                spineNodes = doc.getElementsByTagName("spine");
            }
            if (spineNodes.getLength() > 0 && spineNodes.item(0) instanceof Element spineEl) {
                String tocId = spineEl.getAttribute("toc");
                if (ncxHref == null && StringUtils.hasText(tocId) && manifest.containsKey(tocId)) {
                    ncxHref = manifest.get(tocId).href();
                }
            }
            NodeList itemrefs = doc.getElementsByTagNameNS("*", "itemref");
            if (itemrefs.getLength() == 0) {
                itemrefs = doc.getElementsByTagName("itemref");
            }
            for (int i = 0; i < itemrefs.getLength(); i++) {
                if (!(itemrefs.item(i) instanceof Element el)) {
                    continue;
                }
                String idref = el.getAttribute("idref");
                if (StringUtils.hasText(idref)) {
                    spineItemIds.add(idref);
                }
            }

            if (spineItemIds.isEmpty()) {
                for (ManifestItem item : manifest.values()) {
                    if (isReadableHtmlMediaType(item.mediaType())) {
                        spineItemIds.add(item.id());
                    }
                }
            }

            String baseDir = parentDir(opfPath);
            return new OpfData(title, author, baseDir, manifest, spineItemIds, navHref, ncxHref);
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BadRequestException("解析 EPUB 目录结构失败");
        }
    }

    private Map<String, String> extractTocTitles(Map<String, byte[]> entries, OpfData opf) {
        Map<String, String> titles = new HashMap<>();
        if (StringUtils.hasText(opf.navHref())) {
            String navPath = resolveRelativePath(opf.baseDir(), opf.navHref());
            byte[] navBytes = findEntryBytes(entries, navPath);
            if (navBytes != null) {
                parseNavTitles(new String(navBytes, StandardCharsets.UTF_8), parentDir(navPath), titles);
            }
        }
        if (titles.isEmpty() && StringUtils.hasText(opf.ncxHref())) {
            String ncxPath = resolveRelativePath(opf.baseDir(), opf.ncxHref());
            byte[] ncxBytes = findEntryBytes(entries, ncxPath);
            if (ncxBytes != null) {
                parseNcxTitles(new String(ncxBytes, StandardCharsets.UTF_8), parentDir(ncxPath), titles);
            }
        }
        return titles;
    }

    private void parseNavTitles(String navXml, String navDir, Map<String, String> out) {
        try {
            Document doc = EpubHtmlSanitizer.parseXmlSafely(navXml);
            NodeList anchors = doc.getElementsByTagNameNS("*", "a");
            if (anchors.getLength() == 0) {
                anchors = doc.getElementsByTagName("a");
            }
            for (int i = 0; i < anchors.getLength(); i++) {
                if (!(anchors.item(i) instanceof Element a)) {
                    continue;
                }
                String href = a.getAttribute("href");
                String label = a.getTextContent() != null ? a.getTextContent().replaceAll("\\s+", " ").trim() : "";
                if (StringUtils.hasText(href) && StringUtils.hasText(label)) {
                    String resolved = resolveRelativePath(navDir, href);
                    out.putIfAbsent(resolved, label);
                }
            }
        } catch (Exception ignored) {
            // 忽略 nav 解析失败，继续使用章节标题回退
        }
    }

    private void parseNcxTitles(String ncxXml, String ncxDir, Map<String, String> out) {
        try {
            Document doc = EpubHtmlSanitizer.parseXmlSafely(ncxXml);
            NodeList navPoints = doc.getElementsByTagNameNS("*", "navPoint");
            if (navPoints.getLength() == 0) {
                navPoints = doc.getElementsByTagName("navPoint");
            }
            for (int i = 0; i < navPoints.getLength(); i++) {
                if (!(navPoints.item(i) instanceof Element np)) {
                    continue;
                }
                String label = firstDescendantText(np, "text");
                String src = firstDescendantAttr(np, "content", "src");
                if (StringUtils.hasText(src) && StringUtils.hasText(label)) {
                    String resolved = resolveRelativePath(ncxDir, src);
                    out.putIfAbsent(resolved, label.replaceAll("\\s+", " ").trim());
                }
            }
        } catch (Exception ignored) {
            // 忽略 ncx 解析失败
        }
    }

    private static String firstElementText(Document doc, String localName) {
        NodeList nodes = doc.getElementsByTagNameNS("*", localName);
        if (nodes.getLength() == 0) {
            nodes = doc.getElementsByTagName(localName);
        }
        for (int i = 0; i < nodes.getLength(); i++) {
            String text = nodes.item(i).getTextContent();
            if (StringUtils.hasText(text)) {
                return text.replaceAll("\\s+", " ").trim();
            }
        }
        return null;
    }

    private static String firstDescendantText(Element parent, String localName) {
        NodeList nodes = parent.getElementsByTagNameNS("*", localName);
        if (nodes.getLength() == 0) {
            nodes = parent.getElementsByTagName(localName);
        }
        return nodes.getLength() > 0 ? nodes.item(0).getTextContent() : null;
    }

    private static String firstDescendantAttr(Element parent, String localName, String attr) {
        NodeList nodes = parent.getElementsByTagNameNS("*", localName);
        if (nodes.getLength() == 0) {
            nodes = parent.getElementsByTagName(localName);
        }
        if (nodes.getLength() > 0 && nodes.item(0) instanceof Element el) {
            return el.getAttribute(attr);
        }
        return null;
    }

    private static boolean isReadableHtmlMediaType(String mediaType) {
        if (!StringUtils.hasText(mediaType)) {
            return false;
        }
        String lower = mediaType.toLowerCase(Locale.ROOT);
        return lower.contains("xhtml") || lower.contains("html");
    }

    private static String parentDir(String path) {
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(0, slash) : "";
    }

    static String resolveRelativePath(String baseDir, String rawHref) {
        String href = rawHref;
        int hashIdx = href.indexOf('#');
        if (hashIdx >= 0) {
            href = href.substring(0, hashIdx);
        }
        href = decodeUrlSafely(href).replace('\\', '/').trim();
        String combined = StringUtils.hasText(baseDir) ? baseDir + "/" + href : href;
        String[] segments = combined.split("/");
        List<String> resolved = new ArrayList<>();
        for (String seg : segments) {
            if (seg.isEmpty() || ".".equals(seg)) {
                continue;
            }
            if ("..".equals(seg)) {
                if (!resolved.isEmpty()) {
                    resolved.remove(resolved.size() - 1);
                }
            } else {
                resolved.add(seg);
            }
        }
        return String.join("/", resolved);
    }

    private static String decodeUrlSafely(String raw) {
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return raw;
        }
    }

    private static byte[] findEntryBytes(Map<String, byte[]> entries, String targetPath) {
        byte[] exact = entries.get(targetPath);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(targetPath)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static String resolveChapterTitle(
            String entryPath,
            Map<String, String> tocTitles,
            String firstHeading,
            int chapterNumber) {
        String fromToc = tocTitles.get(entryPath);
        if (StringUtils.hasText(fromToc)) {
            return truncateTitle(fromToc.trim());
        }
        if (StringUtils.hasText(firstHeading)) {
            return truncateTitle(firstHeading.trim());
        }
        return "Chapter " + chapterNumber;
    }

    private static String truncateTitle(String title) {
        return title.length() > 240 ? title.substring(0, 240) : title;
    }

    private static String stripExtension(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "Untitled Book";
        }
        int dot = filename.lastIndexOf('.');
        String base = dot > 0 ? filename.substring(0, dot) : filename;
        return StringUtils.hasText(base) ? base.trim() : "Untitled Book";
    }

    private record ManifestItem(String id, String href, String mediaType, String properties) {
    }

    private record OpfData(
            String title,
            String author,
            String baseDir,
            Map<String, ManifestItem> manifest,
            List<String> spineItemIds,
            String navHref,
            String ncxHref) {
    }
}
