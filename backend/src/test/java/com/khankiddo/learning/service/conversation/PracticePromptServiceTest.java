package com.khankiddo.learning.service.conversation;

import com.khankiddo.learning.dto.conversation.PracticePromptRequest;
import com.khankiddo.learning.dto.conversation.PracticePromptResponse;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.prompt.PromptLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PracticePromptServiceTest {

    private PracticePromptService service;

    @BeforeEach
    void setUp() {
        service = new PracticePromptService(new PromptLoader());
    }

    @Test
    void assemblesThreeGoalsInRankOrder() {
        PracticePromptRequest request = PracticePromptRequest.builder()
                .goals(List.of(
                        goal(3, "第三人称单数", "本场漏加 s", "先看主语", "He go.", "He goes."),
                        goal(1, "过去时", "用了现在时", "先定时间", "Yesterday I go.", "Yesterday I went."),
                        goal(2, "冠词", "首次提及漏 a", "先判断是否已知", "I saw cat.", "I saw a cat.")))
                .build();

        String prompt = service.assemble(request).getPrompt();

        assertThat(prompt).contains("Spoken English Practice Partner");
        assertThat(prompt.indexOf("### 1. 过去时")).isLessThan(prompt.indexOf("### 2. 冠词"));
        assertThat(prompt.indexOf("### 2. 冠词")).isLessThan(prompt.indexOf("### 3. 第三人称单数"));
        assertThat(prompt).contains("- Last time: 用了现在时");
        assertThat(prompt).doesNotContain("- Cue:");
        assertThat(prompt).doesNotContain("先定时间");
        assertThat(prompt).contains("- Evidence: `Yesterday I go.` → `Yesterday I went.`");
        assertThat(prompt).doesNotContain("## Extra vocabulary");
        assertThat(prompt).doesNotContain("pointId");
        assertThat(prompt).doesNotContain("habitKey");
        assertThat(prompt).doesNotContain("null");
        assertThat(prompt).contains("[KK_META v1 {\"type\":\"practice_prompt\"}]");
    }

    @Test
    void appendsMetadataIdsWhenPresent() {
        PracticePromptRequest request = PracticePromptRequest.builder()
                .goals(List.of(goal(1, "过去时")))
                .memoryIds(List.of(7L, 8L))
                .cardIds(List.of("card-a"))
                .pointIds(List.of("PAST_SIMPLE_DONE"))
                .build();

        String prompt = service.assemble(request).getPrompt();

        assertThat(prompt).contains("[KK_META v1 ");
        assertThat(prompt).contains("\"memoryIds\":[7,8]");
        assertThat(prompt).contains("\"cardIds\":[\"card-a\"]");
        assertThat(prompt).contains("\"pointIds\":[\"PAST_SIMPLE_DONE\"]");
        assertThat(prompt).contains("\"type\":\"practice_prompt\"");
    }

    @Test
    void assemblesTwoAndOneGoal() {
        String two = service.assemble(PracticePromptRequest.builder()
                .goals(List.of(goal(2, "冠词"), goal(1, "过去时")))
                .build()).getPrompt();
        String twoGoals = two.substring(two.indexOf("## Weak points"));
        assertThat(twoGoals).contains("### 1. 过去时").contains("### 2. 冠词").doesNotContain("### 3.");

        String one = service.assemble(PracticePromptRequest.builder()
                .goals(List.of(goal(1, "过去时")))
                .build()).getPrompt();
        String oneGoals = one.substring(one.indexOf("## Weak points"));
        assertThat(oneGoals).contains("### 1. 过去时").doesNotContain("### 2.");
    }

    @Test
    void omitsOptionalGoalLinesWhenBlank() {
        PracticePromptRequest.Goal goal = PracticePromptRequest.Goal.builder()
                .rank(1)
                .title("过去时")
                .diagnosis("  ")
                .coaching(null)
                .originalSentence("Yesterday I go.")
                .targetSentence("  ")
                .build();

        String prompt = service.assemble(PracticePromptRequest.builder()
                .goals(List.of(goal))
                .build()).getPrompt();

        assertThat(prompt).contains("### 1. 过去时");
        assertThat(prompt).doesNotContain("- Last time:");
        assertThat(prompt).doesNotContain("- Cue:");
        assertThat(prompt).doesNotContain("- Evidence:");
        assertThat(prompt).doesNotContain("Last time: null");
    }

    @Test
    void vocabularyOnlyOmitsGoalBlock() {
        PracticePromptRequest request = PracticePromptRequest.builder()
                .vocabulary(List.of(vocab("售后服务", "after-sales service", "How can I say 售后服务?")))
                .build();

        String prompt = service.assemble(request).getPrompt();

        assertThat(prompt).contains("## Extra vocabulary");
        assertThat(prompt).contains("Count: 1");
        assertThat(prompt).contains("### 1.");
        assertThat(prompt).contains("- Clue / learner's old phrasing: 售后服务");
        assertThat(prompt).contains("- Target (SECRET — do NOT say before they try): after-sales service");
        assertThat(prompt).contains("- Last said: `How can I say 售后服务?`");
        assertThat(prompt).doesNotContain("## Weak points");
        assertThat(prompt).contains("## How to run this chat");
        assertThat(prompt.indexOf("# Material")).isLessThan(prompt.indexOf("## How to run this chat"));
        assertThat(prompt).doesNotContain("Add-ons only");
    }

    @Test
    void omitsVocabularyBlockWhenEmpty() {
        String prompt = service.assemble(PracticePromptRequest.builder()
                .goals(List.of(goal(1, "过去时")))
                .vocabulary(List.of())
                .build()).getPrompt();

        assertThat(prompt).contains("## Weak points");
        assertThat(prompt).doesNotContain("## Extra vocabulary");
    }

    @Test
    void trimsAndDeduplicatesVocabulary() {
        PracticePromptRequest request = PracticePromptRequest.builder()
                .goals(List.of(goal(1, " 过去时 ")))
                .vocabulary(List.of(
                        vocab(" 售后服务 ", " after-sales service ", "  How can I say 售后服务?  "),
                        vocab("售后服务", "after-sales service", "ignored duplicate"),
                        vocab("宣传", "promote", null)))
                .build();

        String prompt = service.assemble(request).getPrompt();

        assertThat(prompt).contains("### 1. 过去时");
        assertThat(prompt).contains("Count: 2");
        assertThat(prompt).contains("- Clue / learner's old phrasing: 售后服务");
        assertThat(prompt).contains("- Target (SECRET — do NOT say before they try): after-sales service");
        assertThat(prompt).contains("- Clue / learner's old phrasing: 宣传");
        assertThat(prompt).contains("- Target (SECRET — do NOT say before they try): promote");
        assertThat(prompt).contains("- Last said: `How can I say 售后服务?`");
        assertThat(prompt).doesNotContain("ignored duplicate");
        assertThat(countOccurrences(prompt, "after-sales service")).isEqualTo(1);
    }

    @Test
    void rejectsEmptyGoalsAndVocabulary() {
        assertThatThrownBy(() -> service.assemble(PracticePromptRequest.builder().build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("请至少选择一项薄弱点或词汇");

        assertThatThrownBy(() -> service.assemble(PracticePromptRequest.builder()
                .goals(List.of())
                .vocabulary(List.of())
                .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("请至少选择一项薄弱点或词汇");
    }

    @Test
    void rejectsMoreThanThreeItems() {
        assertThatThrownBy(() -> service.assemble(PracticePromptRequest.builder()
                .goals(List.of(goal(1, "a"), goal(2, "b"), goal(3, "c"),
                        PracticePromptRequest.Goal.builder().rank(1).title("d").build()))
                .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("薄弱点最多 3 项");

        assertThatThrownBy(() -> service.assemble(PracticePromptRequest.builder()
                .vocabulary(List.of(
                        vocab("a", "a", null),
                        vocab("b", "b", null),
                        vocab("c", "c", null),
                        vocab("d", "d", null)))
                .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("词汇最多 3 项");
    }

    @Test
    void rejectsDuplicateOrOutOfRangeRank() {
        assertThatThrownBy(() -> service.assemble(PracticePromptRequest.builder()
                .goals(List.of(goal(1, "过去时"), goal(1, "冠词")))
                .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("rank 不能重复");

        assertThatThrownBy(() -> service.assemble(PracticePromptRequest.builder()
                .goals(List.of(PracticePromptRequest.Goal.builder().rank(4).title("越界").build()))
                .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("rank 仅允许 1–3");
    }

    @Test
    void rejectsBlankRequiredFields() {
        assertThatThrownBy(() -> service.assemble(PracticePromptRequest.builder()
                .goals(List.of(PracticePromptRequest.Goal.builder().rank(1).title("  ").build()))
                .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("薄弱点标题不能为空");

        assertThatThrownBy(() -> service.assemble(PracticePromptRequest.builder()
                .vocabulary(List.of(vocab("  ", "promote", null)))
                .build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("词汇正面不能为空");
    }

    @Test
    void responseContainsTrainingRules() {
        PracticePromptResponse response = service.assemble(PracticePromptRequest.builder()
                .goals(List.of(goal(1, "过去时")))
                .build());

        String prompt = response.getPrompt();
        assertThat(prompt)
                .contains("zero grammar terms")
                .contains("开启语音练习")
                .contains("without saying any word from `Target`")
                .contains("never as a quiz or checklist")
                .doesNotContain("Phase 1")
                .doesNotContain("Phase 2")
                .doesNotContain("e.g.");
        assertThat(prompt.indexOf("# Material")).isLessThan(prompt.indexOf("## How to run this chat"));
    }

    @Test
    void omitsCoachingFromAssembledPrompt() {
        String prompt = service.assemble(PracticePromptRequest.builder()
                .goals(List.of(goal(1, "过去时", "用了现在时", "用纠正句重说一句",
                        "Yesterday I go.", "Yesterday I went.")))
                .build()).getPrompt();

        assertThat(prompt).contains("### 1. 过去时");
        assertThat(prompt).contains("- Last time: 用了现在时");
        assertThat(prompt).doesNotContain("- Cue:");
        assertThat(prompt).doesNotContain("用纠正句重说一句");
    }

    private static PracticePromptRequest.Goal goal(int rank, String title) {
        return PracticePromptRequest.Goal.builder().rank(rank).title(title).build();
    }

    private static PracticePromptRequest.Goal goal(
            int rank, String title, String diagnosis, String coaching, String original, String target) {
        return PracticePromptRequest.Goal.builder()
                .rank(rank)
                .title(title)
                .diagnosis(diagnosis)
                .coaching(coaching)
                .originalSentence(original)
                .targetSentence(target)
                .build();
    }

    private static PracticePromptRequest.Vocabulary vocab(String front, String back, String original) {
        return PracticePromptRequest.Vocabulary.builder()
                .front(front)
                .back(back)
                .originalSentence(original)
                .build();
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int from = 0;
        while (true) {
            int index = haystack.indexOf(needle, from);
            if (index < 0) {
                return count;
            }
            count++;
            from = index + needle.length();
        }
    }
}
