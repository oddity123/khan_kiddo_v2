package com.khankiddo.learning.reading;

import com.khankiddo.learning.config.ReadingProperties;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.reading.parser.EpubReadingParser;
import com.khankiddo.learning.reading.parser.ParsedReadingDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EpubReadingParserTest {

    private EpubReadingParser parser;

    @BeforeEach
    void setUp() {
        parser = new EpubReadingParser(new ReadingProperties());
    }

    @Test
    void parse_epub2WithNcxAndScript_sanitizesHtmlAndExtractsToc() throws Exception {
        byte[] epub = buildZip(Map.of(
                "META-INF/container.xml", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                          <rootfiles>
                            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                          </rootfiles>
                        </container>
                        """,
                "OEBPS/content.opf", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                            <dc:title>Quiet Morning</dc:title>
                            <dc:creator>Jane Author</dc:creator>
                          </metadata>
                          <manifest>
                            <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                            <item id="ch1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
                            <item id="ch2" href="Text/ch2.xhtml" media-type="application/xhtml+xml"/>
                          </manifest>
                          <spine toc="ncx">
                            <itemref idref="ch1"/>
                            <itemref idref="ch2"/>
                          </spine>
                        </package>
                        """,
                "OEBPS/toc.ncx", """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                          <navMap>
                            <navPoint id="p1" playOrder="1">
                              <navLabel><text>1. Dawn</text></navLabel>
                              <content src="Text/ch1.xhtml"/>
                            </navPoint>
                            <navPoint id="p2" playOrder="2">
                              <navLabel><text>2. Noon</text></navLabel>
                              <content src="Text/ch2.xhtml#top"/>
                            </navPoint>
                          </navMap>
                        </ncx>
                        """,
                "OEBPS/Text/ch1.xhtml", """
                        <!DOCTYPE html>
                        <html xmlns="http://www.w3.org/1999/xhtml">
                        <head><title>Dawn</title><script>alert(1)</script></head>
                        <body>
                          <h1>Dawn</h1>
                          <p>Rain&nbsp;fell gently&mdash;and <em>quietly</em>.<script>evil()</script></p>
                        </body>
                        </html>
                        """,
                "OEBPS/Text/ch2.xhtml", """
                        <html xmlns="http://www.w3.org/1999/xhtml">
                        <body><p>By noon the sky cleared.</p></body>
                        </html>
                        """
        ));

        ParsedReadingDocument doc = parser.parse(new ByteArrayInputStream(epub), "sample.epub");

        assertThat(doc.title()).isEqualTo("Quiet Morning");
        assertThat(doc.author()).isEqualTo("Jane Author");
        assertThat(doc.chapters()).hasSize(2);
        assertThat(doc.chapters().get(0).title()).isEqualTo("1. Dawn");
        assertThat(doc.chapters().get(0).contentHtml())
                .doesNotContain("<script")
                .doesNotContain("alert(1)")
                .contains("<em>quietly</em>")
                .contains("<h2>Dawn</h2>");
        assertThat(doc.chapters().get(1).title()).isEqualTo("2. Noon");
        assertThat(doc.totalWords()).isGreaterThan(5);
    }

    @Test
    void parse_epub3WithNav_extractsChapters() throws Exception {
        byte[] epub = buildZip(Map.of(
                "META-INF/container.xml", """
                        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                          <rootfiles>
                            <rootfile full-path="package.opf" media-type="application/oebps-package+xml"/>
                          </rootfiles>
                        </container>
                        """,
                "package.opf", """
                        <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                            <dc:title>EPUB3 Book</dc:title>
                          </metadata>
                          <manifest>
                            <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                            <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                          </manifest>
                          <spine>
                            <itemref idref="c1"/>
                          </spine>
                        </package>
                        """,
                "nav.xhtml", """
                        <html xmlns="http://www.w3.org/1999/xhtml">
                          <body><nav><ol><li><a href="c1.xhtml">Prologue</a></li></ol></nav></body>
                        </html>
                        """,
                "c1.xhtml", """
                        <html xmlns="http://www.w3.org/1999/xhtml">
                          <body><p>A brisk wind swept across the harbor.</p></body>
                        </html>
                        """
        ));

        ParsedReadingDocument doc = parser.parse(new ByteArrayInputStream(epub), "epub3.epub");

        assertThat(doc.title()).isEqualTo("EPUB3 Book");
        assertThat(doc.chapters()).hasSize(1);
        assertThat(doc.chapters().get(0).title()).isEqualTo("Prologue");
        assertThat(doc.chapters().get(0).wordCount()).isEqualTo(7);
    }

    @Test
    void parse_rejectsZipSlipEntry() throws Exception {
        byte[] malicious = buildZip(Map.of(
                "../../etc/passwd", "root:x:0:0"
        ));

        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream(malicious), "bad.epub"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("非法路径");
    }

    private static byte[] buildZip(Map<String, String> files) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> entry : files.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return out.toByteArray();
    }
}
