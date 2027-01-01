package com.khankiddo.learning.conversation;

import com.khankiddo.learning.dto.conversation.ActionCardDiagnosisResultDto;
import com.khankiddo.learning.llm.ResolvedLlmModel;
import com.khankiddo.learning.llm.StructuredLlmCall;
import com.khankiddo.learning.llm.StructuredLlmInvoker;
import com.khankiddo.learning.llm.StructuredOutputContract;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Stage 3 教育总结 / 行动卡诊断：通过 {@link StructuredLlmInvoker} 单次非流式结构化调用。
 */
@Component
@RequiredArgsConstructor
public class EducationalSummaryClient {

    private final StructuredLlmInvoker structuredLlmInvoker;

    public ActionCardDiagnosisResultDto diagnose(String systemPrompt, String userPrompt, ResolvedLlmModel model) {
        return structuredLlmInvoker.invoke(StructuredLlmCall.<ActionCardDiagnosisResultDto>builder()
                .stage(ConversationAnalysisCallLog.STAGE_SUMMARY)
                .contract(StructuredOutputContract.EDUCATIONAL_SUMMARY)
                .model(model)
                .baseSystemPrompt(systemPrompt)
                .userPrompt(userPrompt)
                .responseType(ActionCardDiagnosisResultDto.class)
                .build());
    }
}
