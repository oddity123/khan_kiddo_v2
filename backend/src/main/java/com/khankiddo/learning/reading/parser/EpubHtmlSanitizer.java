package com.khankiddo.learning.reading.parser;

import org.springframework.util.StringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 将 EPUB XHTML/HTML 清洗为仅保留语义排版标签的安全正文片段。
 */
public final class EpubHtmlSanitizer {

    private static final Set<String> SKIP_ELEMENTS = Set.of(
            "script", "style", "svg", "img", "image", "iframe", "frame",
            "object", "embed", "audio", "video", "canvas", "nav", "noscript", "head"
    );

    private static final Map<String, String> NAMED_ENTITIES = Map.ofEntries(
            Map.entry("nbsp", "&#160;"),
            Map.entry("mdash", "&#8212;"),
            Map.entry("ndash", "&#8211;"),
            Map.entry("ldquo", "&#8220;"),
            Map.entry("rdquo", "&#8221;"),
            Map.entry("lsquo", "&#8216;"),
            Map.entry("rsquo", "&#8217;"),
            Map.entry("hellip", "&#8230;"),
            Map.entry("copy", "&#169;"),
            Map.entry("reg", "&#174;"),
            Map.entry("trade", "&#8482;"),
            Map.entry("bull", "&#8226;"),
            Map.entry("middot", "&#183;"),
            Map.entry("times", "&#215;"),
            Map.entry("divide", "&#247;"),
            Map.entry("eacute", "&#233;"),
            Map.entry("egrave", "&#232;"),
            Map.entry("aacute", "&#225;"),
            Map.entry("agrave", "&#224;"),
            Map.entry("uuml", "&#252;"),
            Map.entry("ouml", "&#246;"),
            Map.entry("auml", "&#228;"),
            Map.entry("ccedil", "&#231;"),
            Map.entry("ntilde", "&#241;")
    );

    private static final Pattern DOCTYPE_PATTERN = Pattern.compile("<!DOCTYPE[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ENTITY_PATTERN = Pattern.compile("&([a-zA-Z]{2,12});");
    private static final Pattern VOID_TAG_PATTERN = Pattern.compile(
            "<(br|hr|img|meta|link|input)(\\s[^>]*)?(?<!/)>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SCRIPT_STYLE_PATTERN = Pattern.compile(
            "<(script|style|head|svg|nav|noscript)\\b[^>]*>.*?</\\1>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern BLOCK_SPLIT_PATTERN = Pattern.compile(
            "</?(?:p|div|h[1-6]|li|blockquote|section|article|tr|br)\\b[^>]*>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG_PATTERN = Pattern.compile("<[^>]+>");
    private static final Pattern WORD_PATTERN = Pattern.compile("[A-Za-z0-9]+(?:['’\\-][A-Za-z0-9]+)*");
    private static final Pattern HEADING_PATTERN = Pattern.compile("<h[23][^>]*>(.*?)</h[23]>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private EpubHtmlSanitizer() {
    }

    public record SanitizedResult(String html, String firstHeading, int wordCount) {
    }

    public static SanitizedResult sanitize(String rawXhtml, int maxChars) {
        if (!StringUtils.hasText(rawXhtml)) {
            return new SanitizedResult("", null, 0);
        }
        String html = tryDomSanitize(rawXhtml);
        if (html == null) {
            html = fallbackRegexSanitize(rawXhtml);
        }
        if (maxChars > 0 && html.length() > maxChars) {
            html = truncateHtmlSafely(html, maxChars);
        }
        String plain = stripTags(html);
        int words = countWords(plain);
        String heading = extractFirstHeading(html);
        return new SanitizedResult(html, heading, words);
    }

    public static Document parseXmlSafely(String xmlText) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setNamespaceAware(true);
        try {
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        } catch (IllegalArgumentException ignored) {
            // 某些 JAXP 实现可能不支持该属性
        }
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
        return builder.parse(new InputSource(new StringReader(xmlText)));
    }

    public static int countWords(String plainText) {
        if (!StringUtils.hasText(plainText)) {
            return 0;
        }
        Matcher matcher = WORD_PATTERN.matcher(plainText);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    public static String escapeHtml(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String tryDomSanitize(String rawXhtml) {
        try {
            String normalized = normalizeForXml(rawXhtml);
            Document doc = parseXmlSafely(normalized);
            Node root = findBodyNode(doc);
            if (root == null) {
                return null;
            }
            StringBuilder out = new StringBuilder();
            renderChildren(root, out, false);
            String result = out.toString().trim();
            return result.isEmpty() ? "" : result;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String normalizeForXml(String raw) {
        String cleaned = raw;
        if (!cleaned.isEmpty() && cleaned.charAt(0) == '\uFEFF') {
            cleaned = cleaned.substring(1);
        }
        cleaned = DOCTYPE_PATTERN.matcher(cleaned).replaceAll("");
        cleaned = replaceNamedEntities(cleaned);
        cleaned = VOID_TAG_PATTERN.matcher(cleaned).replaceAll("<$1$2/>");
        return cleaned;
    }

    private static String replaceNamedEntities(String input) {
        Matcher matcher = ENTITY_PATTERN.matcher(input);
        StringBuilder sb = new StringBuilder(input.length());
        while (matcher.find()) {
            String name = matcher.group(1);
            String replacement;
            if ("amp".equals(name) || "lt".equals(name) || "gt".equals(name) || "quot".equals(name) || "apos".equals(name)) {
                replacement = "&" + name + ";";
            } else {
                replacement = NAMED_ENTITIES.getOrDefault(name.toLowerCase(Locale.ROOT), " ");
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static Node findBodyNode(Document doc) {
        NodeList bodies = doc.getElementsByTagNameNS("*", "body");
        if (bodies != null && bodies.getLength() > 0) {
            return bodies.item(0);
        }
        bodies = doc.getElementsByTagName("body");
        if (bodies != null && bodies.getLength() > 0) {
            return bodies.item(0);
        }
        return doc.getDocumentElement();
    }

    private static void renderChildren(Node parent, StringBuilder out, boolean insideBlock) {
        NodeList children = parent.getChildNodes();
        if (children == null) {
            return;
        }
        StringBuilder inlineBuffer = insideBlock ? null : new StringBuilder();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.TEXT_NODE || child.getNodeType() == Node.CDATA_SECTION_NODE) {
                String text = collapseInlineWhitespace(child.getTextContent());
                if (!text.isEmpty()) {
                    String escaped = escapeHtml(text);
                    if (insideBlock) {
                        out.append(escaped);
                    } else {
                        inlineBuffer.append(escaped);
                    }
                }
            } else if (child.getNodeType() == Node.ELEMENT_NODE) {
                Element el = (Element) child;
                String tag = localName(el);
                if (SKIP_ELEMENTS.contains(tag)) {
                    continue;
                }
                if (isBlockTag(tag)) {
                    flushInlineBuffer(inlineBuffer, out);
                    renderBlockElement(el, tag, out);
                } else {
                    if (insideBlock) {
                        renderInlineElement(el, tag, out);
                    } else {
                        renderInlineElement(el, tag, inlineBuffer);
                    }
                }
            }
        }
        flushInlineBuffer(inlineBuffer, out);
    }

    private static void flushInlineBuffer(StringBuilder inlineBuffer, StringBuilder out) {
        if (inlineBuffer == null) {
            return;
        }
        String text = inlineBuffer.toString().trim();
        inlineBuffer.setLength(0);
        if (!text.isEmpty() && !stripTags(text).trim().isEmpty()) {
            out.append("<p>").append(text).append("</p>\n");
        }
    }

    private static void renderBlockElement(Element el, String tag, StringBuilder out) {
        switch (tag) {
            case "h1", "h2" -> wrapNonEmptyBlock("h2", el, out);
            case "h3", "h4", "h5", "h6" -> wrapNonEmptyBlock("h3", el, out);
            case "p" -> wrapNonEmptyBlock("p", el, out);
            case "blockquote" -> {
                StringBuilder inner = new StringBuilder();
                renderChildren(el, inner, false);
                String content = inner.toString().trim();
                if (!content.isEmpty()) {
                    out.append("<blockquote>").append(content).append("</blockquote>\n");
                }
            }
            case "ul", "ol" -> {
                StringBuilder inner = new StringBuilder();
                renderChildren(el, inner, false);
                String content = inner.toString().trim();
                if (!content.isEmpty()) {
                    out.append('<').append(tag).append('>').append(content).append("</").append(tag).append(">\n");
                }
            }
            case "li" -> wrapNonEmptyBlock("li", el, out);
            case "hr" -> out.append("<hr/>\n");
            default -> renderChildren(el, out, false);
        }
    }

    private static void wrapNonEmptyBlock(String targetTag, Element el, StringBuilder out) {
        StringBuilder inner = new StringBuilder();
        renderChildren(el, inner, true);
        String content = inner.toString().trim();
        if (!content.isEmpty() && !stripTags(content).trim().isEmpty()) {
            out.append('<').append(targetTag).append('>').append(content).append("</").append(targetTag).append(">\n");
        }
    }

    private static void renderInlineElement(Element el, String tag, StringBuilder out) {
        switch (tag) {
            case "br" -> out.append("<br/>");
            case "em", "i" -> wrapInline("em", el, out);
            case "strong", "b" -> wrapInline("strong", el, out);
            default -> renderChildren(el, out, true);
        }
    }

    private static void wrapInline(String targetTag, Element el, StringBuilder out) {
        StringBuilder inner = new StringBuilder();
        renderChildren(el, inner, true);
        String content = inner.toString();
        if (!content.trim().isEmpty()) {
            out.append('<').append(targetTag).append('>').append(content).append("</").append(targetTag).append('>');
        }
    }

    private static boolean isBlockTag(String tag) {
        return switch (tag) {
            case "h1", "h2", "h3", "h4", "h5", "h6", "p", "div", "section", "article",
                 "blockquote", "ul", "ol", "li", "hr", "header", "footer", "aside", "pre" -> true;
            default -> false;
        };
    }

    private static String localName(Element el) {
        String name = el.getLocalName();
        if (!StringUtils.hasText(name)) {
            name = el.getTagName();
        }
        int colon = name.indexOf(':');
        if (colon >= 0) {
            name = name.substring(colon + 1);
        }
        return name.toLowerCase(Locale.ROOT);
    }

    private static String collapseInlineWhitespace(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[\\t\\n\\r ]+", " ");
    }

    private static String fallbackRegexSanitize(String rawHtml) {
        String withoutScripts = SCRIPT_STYLE_PATTERN.matcher(rawHtml).replaceAll(" ");
        String normalizedEntities = replaceNamedEntities(withoutScripts);
        String[] chunks = BLOCK_SPLIT_PATTERN.split(normalizedEntities);
        StringBuilder out = new StringBuilder();
        for (String chunk : chunks) {
            String text = TAG_PATTERN.matcher(chunk).replaceAll(" ");
            text = decodeBasicNumericEntities(text).replaceAll("\\s+", " ").trim();
            if (!text.isEmpty()) {
                out.append("<p>").append(escapeHtml(text)).append("</p>\n");
            }
        }
        return out.toString().trim();
    }

    private static String decodeBasicNumericEntities(String text) {
        return text.replace("&#160;", " ")
                .replace("&#8212;", "—")
                .replace("&#8211;", "–")
                .replace("&#8220;", "“")
                .replace("&#8221;", "”")
                .replace("&#8216;", "‘")
                .replace("&#8217;", "’")
                .replace("&#8230;", "…")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }

    private static String stripTags(String html) {
        return TAG_PATTERN.matcher(html).replaceAll(" ");
    }

    private static String extractFirstHeading(String html) {
        Matcher matcher = HEADING_PATTERN.matcher(html);
        if (matcher.find()) {
            String raw = stripTags(matcher.group(1)).replaceAll("\\s+", " ").trim();
            return raw.isEmpty() ? null : decodeBasicNumericEntities(raw);
        }
        return null;
    }

    private static String truncateHtmlSafely(String html, int maxChars) {
        int cut = html.lastIndexOf("</p>", maxChars);
        if (cut > 0) {
            return html.substring(0, cut + 4);
        }
        return html.substring(0, maxChars);
    }
}
