package com.khankiddo.learning.reading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.reading.dto.ReadingLookupRequest;
import com.khankiddo.learning.reading.dto.ReadingLookupResponse;
import com.khankiddo.learning.reading.dto.ReadingSentenceLookupDto;
import com.khankiddo.learning.reading.dto.ReadingWordLookupDto;
import com.khankiddo.learning.reading.lookup.ReadingLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReadingFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ReadingLookupService readingLookupService;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM growth_card_evidence");
        jdbcTemplate.update("DELETE FROM growth_card");
        jdbcTemplate.update("DELETE FROM reading_chapter");
        jdbcTemplate.update("DELETE FROM reading_book");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void importEpubReadProgressAndCollectGrowthCards() throws Exception {
        String aliceToken = registerAndLogin("alice_reader");
        String bobToken = registerAndLogin("bob_reader");

        byte[] epubBytes = buildMinimalEpub();
        MockMultipartFile file = new MockMultipartFile(
                "file", "morning.epub", "application/epub+zip", epubBytes);

        // 1. Import EPUB
        MvcResult importRes = mockMvc.perform(multipart("/api/reading/books/import")
                        .file(file)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Morning Notes"))
                .andExpect(jsonPath("$.totalChapters").value(1))
                .andReturn();
        String bookId = objectMapper.readTree(importRes.getResponse().getContentAsString())
                .get("bookId").asText();

        // 2. User isolation: Bob cannot access Alice's book
        mockMvc.perform(get("/api/reading/books/" + bookId)
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isBadRequest());

        // 3. Read chapter & update progress
        mockMvc.perform(get("/api/reading/books/" + bookId + "/chapters/0")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contentHtml").value(org.hamcrest.Matchers.containsString("Quiet curiosity")));

        mockMvc.perform(put("/api/reading/books/" + bookId + "/progress")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"chapterIndex\":0,\"scrollProgress\":0.45}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scrollProgress").value(0.45));

        // 4. Collect word directly without prior lookup (auto-completes back via ReadingLookupService)
        when(readingLookupService.lookup(any(ReadingLookupRequest.class))).thenReturn(
                ReadingLookupResponse.builder()
                        .mode("word")
                        .text("curiosity")
                        .wordResult(ReadingWordLookupDto.builder()
                                .word("curiosity")
                                .lemma("curiosity")
                                .phonetic("/ˌkjʊriˈɑːsəti/")
                                .senses(List.of(ReadingWordLookupDto.SenseItem.builder()
                                        .partOfSpeech("n.")
                                        .meaning("好奇心")
                                        .build()))
                                .contextMeaning("此处指保持探索欲。")
                                .collocations(List.of())
                                .build())
                        .build()
        );

        MvcResult wordCardRes = mockMvc.perform(post("/api/reading/collect")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bookId": "%s",
                                  "mode": "word",
                                  "front": "curiosity",
                                  "contextSentence": "Quiet curiosity opens new doors.",
                                  "chapterTitle": "Opening"
                                }
                                """.formatted(bookId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("vocab"))
                .andExpect(jsonPath("$.front").value("curiosity"))
                .andExpect(jsonPath("$.back").value("n. 好奇心"))
                .andReturn();
        String wordCardId = objectMapper.readTree(wordCardRes.getResponse().getContentAsString())
                .get("cardId").asText();

        // Idempotent re-collect returns same cardId
        MvcResult dupWordRes = mockMvc.perform(post("/api/reading/collect")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bookId": "%s",
                                  "mode": "word",
                                  "front": "curiosity",
                                  "contextSentence": "Quiet curiosity opens new doors."
                                }
                                """.formatted(bookId)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(objectMapper.readTree(dupWordRes.getResponse().getContentAsString())
                .get("cardId").asText()).isEqualTo(wordCardId);

        // 5. Collect sentence with explicit back/reason -> expression card
        mockMvc.perform(post("/api/reading/collect")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bookId": "%s",
                                  "mode": "sentence",
                                  "front": "Quiet curiosity opens new doors.",
                                  "back": "平静的好奇心会推开新的大门。",
                                  "reason": "短语：open new doors：开启新机遇",
                                  "contextSentence": "Quiet curiosity opens new doors."
                                }
                                """.formatted(bookId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("expression"));

        // 6. Growth cards appear in today's review deck with evidence
        mockMvc.perform(get("/api/growth-cards/today")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // 7. Delete book keeps growth cards intact
        mockMvc.perform(delete("/api/reading/books/" + bookId)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/reading/books")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/api/growth-cards/today")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    private String registerAndLogin(String username) throws Exception {
        String registerBody = objectMapper.writeValueAsString(Map.of(
                "username", username,
                "password", "Password123!",
                "email", username + "@example.com"
        ));
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isOk());
        String loginBody = objectMapper.writeValueAsString(Map.of(
                "username", username,
                "password", "Password123!"
        ));
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.get("token").asText();
    }

    private static byte[] buildMinimalEpub() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            writeEntry(zos, "META-INF/container.xml", """
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                    """);
            writeEntry(zos, "content.opf", """
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Morning Notes</dc:title>
                      </metadata>
                      <manifest>
                        <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="ch1"/>
                      </spine>
                    </package>
                    """);
            writeEntry(zos, "ch1.xhtml", """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                      <body><h2>Opening</h2><p>Quiet curiosity opens new doors.</p></body>
                    </html>
                    """);
        }
        return out.toByteArray();
    }

    private static void writeEntry(ZipOutputStream zos, String name, String content) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }
}
