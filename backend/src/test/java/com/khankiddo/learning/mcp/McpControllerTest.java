package com.khankiddo.learning.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.dto.conversation.ActionCardDto;
import com.khankiddo.learning.dto.conversation.AnalysisErrorDto;
import com.khankiddo.learning.dto.conversation.AnalysisItemDto;
import com.khankiddo.learning.dto.conversation.ChineseExpressionDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisDetailDto;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisListResponse;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisProgress;
import com.khankiddo.learning.dto.conversation.ConversationAnalysisResultDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryOverallDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryReportDto;
import com.khankiddo.learning.dto.conversation.EducationalSummaryStatsDto;
import com.khankiddo.learning.dto.conversation.PerformanceDimensionScoresDto;
import com.khankiddo.learning.extensionconnect.ExtensionConnectTokenSupport;
import com.khankiddo.learning.extensionconnect.ExtensionCredential;
import com.khankiddo.learning.extensionconnect.ExtensionCredentialMapper;
import com.khankiddo.learning.security.SecurityUtils;
import com.khankiddo.learning.service.conversation.ConversationAnalysisService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class McpControllerTest {

    private static final String SAMPLE = """
            User: I go to school yesterday.

            Assistant: What happened at school?
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExtensionCredentialMapper credentialMapper;

    @MockBean
    private ConversationAnalysisService conversationAnalysisService;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM memory_event");
        jdbcTemplate.update("DELETE FROM weakness_memory");
        jdbcTemplate.update("DELETE FROM product_funnel_event");
        jdbcTemplate.update("DELETE FROM conversation_analysis_task");
        jdbcTemplate.update("DELETE FROM conversation_analysis");
        jdbcTemplate.update("DELETE FROM extension_credential");
        jdbcTemplate.update("DELETE FROM extension_connect_session");
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void unauthenticatedPostReturns401WithWwwAuthenticateMetadata() throws Exception {
        mockMvc.perform(post("/api/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate",
                        "Bearer resource_metadata=\"https://khankiddo.top/api/mcp/.well-known/oauth-protected-resource\""));
    }

    @Test
    void protocolLifecycleAndHttpMethods() throws Exception {
        String token = registerAndLogin("mcp_user");

        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\"}}"))
                .andExpect(status().isOk())
                .andExpect(header().string("MCP-Protocol-Version", "2025-06-18"))
                .andExpect(jsonPath("$.result.protocolVersion").value("2025-06-18"))
                .andExpect(jsonPath("$.result.capabilities.tools.listChanged").value(false))
                .andExpect(jsonPath("$.result.capabilities.prompts.listChanged").value(false))
                .andExpect(jsonPath("$.result.serverInfo.name").value("khan-kiddo-mcp"))
                .andExpect(jsonPath("$.result.instructions").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("submit_conversation_analysis"),
                        org.hamcrest.Matchers.containsString("get_analysis_task_status"),
                        org.hamcrest.Matchers.containsString("reportUrl")
                )));

        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"prompts/list\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.prompts.length()").value(1))
                .andExpect(jsonPath("$.result.prompts[0].name").value("conversation-review"));

        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"prompts/get\",\"params\":{\"name\":\"conversation-review\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.messages[0].content.text")
                        .value(org.hamcrest.Matchers.containsString("submit_conversation_analysis")));

        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"prompts/get\",\"params\":{\"name\":\"unknown\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.error.code").value(-32602));

        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"))
                .andExpect(status().isAccepted());

        mockMvc.perform(get("/api/mcp")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "POST"));

        mockMvc.perform(delete("/api/mcp")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.tools.length()").value(5))
                .andExpect(jsonPath("$.result.tools[0].name").value("get_analysis_report"))
                .andExpect(jsonPath("$.result.tools[1].name").value("get_analysis_task_status"))
                .andExpect(jsonPath("$.result.tools[2].name").value("get_weakness_memories"))
                .andExpect(jsonPath("$.result.tools[3].name").value("list_recent_analyses"))
                .andExpect(jsonPath("$.result.tools[4].name").value("submit_conversation_analysis"));
    }

    @Test
    void submitPollReportListAndExtensionTokenWork() throws Exception {
        String tokenA = registerAndLogin("mcp_owner");
        String tokenB = registerAndLogin("mcp_other");
        Long userAId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, "mcp_owner");

        String extToken = ExtensionConnectTokenSupport.newOpaqueToken();
        credentialMapper.insert(ExtensionCredential.builder()
                .userId(userAId)
                .tokenHash(ExtensionConnectTokenSupport.sha256Hex(extToken))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .createdAt(LocalDateTime.now())
                .build());

        String analysisId = UUID.randomUUID().toString();
        doAnswer(invocation -> {
            insertAnalysisRow(analysisId, SecurityUtils.requireUserId());
            ConversationAnalysisResultDto result = ConversationAnalysisResultDto.builder()
                    .analysisId(analysisId)
                    .build();
            @SuppressWarnings("unchecked")
            Consumer<ConversationAnalysisProgress> onProgress = invocation.getArgument(2);
            onProgress.accept(ConversationAnalysisProgress.complete(result));
            return result;
        }).when(conversationAnalysisService).analyzeAndPersist(any(), anyString(), any());

        ConversationAnalysisDetailDto detailDto = sampleDetail(analysisId);
        when(conversationAnalysisService.getDetail(analysisId)).thenReturn(detailDto);
        when(conversationAnalysisService.list(eq(1), eq(5), any())).thenReturn(
                ConversationAnalysisListResponse.builder()
                        .total(1)
                        .records(List.of(ConversationAnalysisListResponse.SummaryRow.builder()
                                .analysisId(analysisId)
                                .status("COMPLETED")
                                .performanceScore(84)
                                .preview("I go to school yesterday.")
                                .createdAt(LocalDateTime.of(2026, 12, 26, 20, 0))
                                .build()))
                        .build()
        );

        String submitReq = objectMapper.writeValueAsString(objectMapper.createObjectNode()
                .put("jsonrpc", "2.0")
                .put("id", 10)
                .put("method", "tools/call")
                .set("params", objectMapper.createObjectNode()
                        .put("name", "submit_conversation_analysis")
                        .set("arguments", objectMapper.createObjectNode()
                                .put("conversationContent", SAMPLE)
                                .put("sourceConversationId", "chatgpt-conv-1"))));

        MvcResult submitResult = mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitReq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andExpect(jsonPath("$.result.structuredContent.sourceType").value("chatgpt_mcp"))
                .andReturn();

        String taskId = objectMapper.readTree(submitResult.getResponse().getContentAsString())
                .path("result").path("structuredContent").path("taskId").asText();
        assertThat(taskId).isNotBlank();

        // Wait for async task to succeed
        JsonNode statusPayload = null;
        for (int i = 0; i < 60; i++) {
            String pollReq = objectMapper.writeValueAsString(objectMapper.createObjectNode()
                    .put("jsonrpc", "2.0")
                    .put("id", 11)
                    .put("method", "tools/call")
                    .set("params", objectMapper.createObjectNode()
                            .put("name", "get_analysis_task_status")
                            .set("arguments", objectMapper.createObjectNode().put("taskId", taskId))));
            MvcResult pollResult = mockMvc.perform(post("/api/mcp")
                            .header("Authorization", "Bearer " + extToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(pollReq))
                    .andExpect(status().isOk())
                    .andReturn();
            statusPayload = objectMapper.readTree(pollResult.getResponse().getContentAsString())
                    .path("result").path("structuredContent");
            if ("SUCCEEDED".equals(statusPayload.path("status").asText())) {
                break;
            }
            Thread.sleep(50);
        }
        assertThat(statusPayload).isNotNull();
        assertThat(statusPayload.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(statusPayload.path("analysisId").asText()).isEqualTo(analysisId);
        assertThat(statusPayload.path("reportSummary").path("performanceScore").asInt()).isEqualTo(84);
        assertThat(statusPayload.path("reportUrl").asText())
                .isEqualTo("https://khankiddo.top/conversation/analyses/" + analysisId);

        // Cross-user isolation: user B cannot read user A's task
        String crossReq = objectMapper.writeValueAsString(objectMapper.createObjectNode()
                .put("jsonrpc", "2.0")
                .put("id", 12)
                .put("method", "tools/call")
                .set("params", objectMapper.createObjectNode()
                        .put("name", "get_analysis_task_status")
                        .set("arguments", objectMapper.createObjectNode().put("taskId", taskId))));
        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(crossReq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(true));

        // Direct report fetch
        String reportReq = objectMapper.writeValueAsString(objectMapper.createObjectNode()
                .put("jsonrpc", "2.0")
                .put("id", 13)
                .put("method", "tools/call")
                .set("params", objectMapper.createObjectNode()
                        .put("name", "get_analysis_report")
                        .set("arguments", objectMapper.createObjectNode().put("analysisId", analysisId))));
        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reportReq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andExpect(jsonPath("$.result.structuredContent.dimensionScores.accuracy").value(78))
                .andExpect(jsonPath("$.result.structuredContent.actionCards[0].headlineZh").value("注意过去时态一致"));

        // Recent analyses list
        String listReq = objectMapper.writeValueAsString(objectMapper.createObjectNode()
                .put("jsonrpc", "2.0")
                .put("id", 14)
                .put("method", "tools/call")
                .set("params", objectMapper.createObjectNode()
                        .put("name", "list_recent_analyses")
                        .set("arguments", objectMapper.createObjectNode())));
        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(listReq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andExpect(jsonPath("$.result.structuredContent.total").value(1))
                .andExpect(jsonPath("$.result.structuredContent.records[0].analysisId").value(analysisId));
    }

    @Test
    void getWeaknessMemoriesToolReturnsUserMemoriesAndFocus() throws Exception {
        String token = registerAndLogin("mcp_mem_user");
        Long userId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE username = ?", Long.class, "mcp_mem_user");
        jdbcTemplate.update("""
                INSERT INTO weakness_memory
                (user_id, title, trigger_cue, canonical_bad, canonical_good, memory_type, family_id, point_id,
                 status, hit_count, recent_hit_count, practiced_count, correct_count, mastery_level,
                 consecutive_correct, first_seen_at, last_seen_at)
                VALUES (?, ?, ?, ?, ?, 'GRAMMAR', 'FAM_TENSE', 'PAST_SIMPLE_DONE',
                        'ACTIVE', 3, 3, 0, 1, 45.00, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """,
                userId,
                "叙述过去经历时滑回原形",
                "看到 yesterday 先改过去式",
                "Yesterday I go home.",
                "Yesterday I went home.");

        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "jsonrpc": "2.0",
                                  "id": 9,
                                  "method": "tools/call",
                                  "params": {
                                    "name": "get_weakness_memories",
                                    "arguments": { "limit": 5 }
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andExpect(jsonPath("$.result.structuredContent.memories[0].title").value("叙述过去经历时滑回原形"))
                .andExpect(jsonPath("$.result.structuredContent.memories[0].triggerCue").value("看到 yesterday 先改过去式"))
                .andExpect(jsonPath("$.result.structuredContent.recommendedFocus.title").value("叙述过去经历时滑回原形"));
    }

    private ConversationAnalysisDetailDto sampleDetail(String analysisId) {
        return ConversationAnalysisDetailDto.builder()
                .analysisId(analysisId)
                .status("COMPLETED")
                .createdAt(LocalDateTime.of(2026, 12, 26, 20, 0))
                .educationalSummary(EducationalSummaryDto.builder()
                        .report(EducationalSummaryReportDto.builder()
                                .overallStats(EducationalSummaryStatsDto.builder()
                                        .performanceScore(84)
                                        .totalSentences(4)
                                        .totalIssues(1)
                                        .chineseExpressionCount(1)
                                        .mainCategory("动词时态")
                                        .dimensionScores(PerformanceDimensionScoresDto.builder()
                                                .naturalness(85)
                                                .accuracy(78)
                                                .fluency(88)
                                                .lexical(86)
                                                .build())
                                        .build())
                                .overallSummary(EducationalSummaryOverallDto.builder()
                                        .levelSummary("整体表达顺畅，主要需注意过去时动词变化。")
                                        .build())
                                .build())
                        .chineseExpressions(List.of(ChineseExpressionDto.builder()
                                .originalSentence("我昨天有点累")
                                .front("有点累")
                                .back("a bit tired")
                                .reason("口语常见缓冲表达")
                                .build()))
                        .build())
                .actionCards(List.of(ActionCardDto.builder()
                        .rank(1)
                        .habitKey("PAST_TENSE")
                        .pointId("PAST_TENSE")
                        .headlineZh("注意过去时态一致")
                        .titleZh("过去时态")
                        .errorCount(1)
                        .build()))
                .items(List.of(AnalysisItemDto.builder()
                        .sentenceId(1L)
                        .originalSentence("I go to school yesterday.")
                        .suggestion("I went to school yesterday.")
                        .errors(List.of(AnalysisErrorDto.builder()
                                .pointId("PAST_TENSE")
                                .type("Grammar")
                                .point("go -> went")
                                .familyTitleZh("动词时态")
                                .errorLevel("medium")
                                .build()))
                        .build()))
                .build();
    }

    private void insertAnalysisRow(String analysisId, Long userId) {
        jdbcTemplate.update(
                "INSERT INTO conversation_analysis (user_id, analysis_id, conversation_content, status) VALUES (?, ?, ?, ?)",
                userId, analysisId, SAMPLE, "COMPLETED");
    }

    private String registerAndLogin(String username) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username
                                + "\",\"password\":\"secret12\",\"email\":\"" + username + "@example.com\"}"))
                .andExpect(status().isOk());
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"secret12\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsString()).path("token").asText();
    }
}
