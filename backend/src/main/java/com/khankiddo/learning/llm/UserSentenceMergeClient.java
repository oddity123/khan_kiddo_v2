package com.khankiddo.learning.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.ai.conversation.model.ConversationMessageDto;
import com.khankiddo.learning.ai.conversation.model.UserSentenceMergeResult;
import com.khankiddo.learning.config.ConversationAnalysisProperties;
import com.khankiddo.learning.conversation.UserSentenceMergeClusterer;
import com.khankiddo.learning.conversation.UserSentenceMergeClusterer.Cluster;
import com.khankiddo.learning.conversation.UserSentenceMergeClusterer.IndexedSentence;
import com.khankiddo.learning.conversation.UserSentenceMergeClusterer.Plan;
import com.khankiddo.learning.conversation.UserSentenceMergeJoiner;
import com.khankiddo.learning.conversation.UtteranceRouter;
import com.khankiddo.learning.log.ConversationAnalysisCallLog;
import com.khankiddo.learning.prompt.PromptLoader;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stage 1.5：只把多句候选簇交给模型做下标分组，原文由 Java 拼接。失败时保留原句。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserSentenceMergeClient {

    static final int BATCH_SENTENCE_LIMIT = 60;
    static final int WINDOW_OVERLAP = 20;

    private final LlmChatModelFactory chatModelFactory;
    private final PromptLoader promptLoader;
    private final ObjectMapper objectMapper;
    private final StructuredOutputNegotiator outputNegotiator;
    private final ConversationAnalysisProperties properties;
    private final UtteranceRouter utteranceRouter;

    public List<String> merge(
            List<ConversationMessageDto> messages,
            List<String> userSentences,
            ResolvedLlmModel model) {
        if (CollectionUtils.isEmpty(userSentences) || !properties.isSentenceMergeEnabled()) {
            return userSentences == null ? List.of() : userSentences;
        }
        try {
            return mergeOrKeep(messages, userSentences, model);
        } catch (RuntimeException ex) {
            log.warn("Stage 1.5 句子合并失败，保留原句: {}", ex.toString());
            return userSentences;
        }
    }

    private List<String> mergeOrKeep(
            List<ConversationMessageDto> messages,
            List<String> userSentences,
            ResolvedLlmModel model) {
        Plan plan = UserSentenceMergeClusterer.cluster(
                messages,
                properties.getSentenceMergeShortAssistantMaxChars(),
                utteranceRouter);
        if (plan.candidates().isEmpty()) {
            return userSentences;
        }
        if (!plan.sentences().equals(userSentences)) {
            log.warn("Stage 1.5 用户句与分离结果不一致，跳过合并 separated={} clustered={}",
                    userSentences.size(), plan.sentences().size());
            return userSentences;
        }
        List<List<Integer>> groups = resolveGroups(plan.candidates(), model);
        if (groups == null) {
            log.warn("Stage 1.5 合并结果未通过校验，保留原句");
            return userSentences;
        }
        return UserSentenceMergeJoiner.apply(userSentences, groups);
    }

    /**
     * @return 校验通过的全部分组；任一调用失败或校验失败时返回 null
     */
    private List<List<Integer>> resolveGroups(List<Cluster> candidates, ResolvedLlmModel model) {
        int maxSentences = Math.max(1, properties.getSentenceMergeMaxSentencesPerCall());
        int totalSentences = candidates.stream().mapToInt(cluster -> cluster.sentences().size()).sum();
        if (totalSentences <= maxSentences) {
            UserSentenceMergeResult result = call(candidates, model, 1, 1);
            if (!isValid(result, candidates)) {
                return null;
            }
            return result.getGroups();
        }

        List<Cluster> giants = new ArrayList<>();
        List<Cluster> normal = new ArrayList<>();
        for (Cluster cluster : candidates) {
            if (cluster.sentences().size() > maxSentences) {
                giants.add(cluster);
            } else {
                normal.add(cluster);
            }
        }
        int batchLimit = Math.min(BATCH_SENTENCE_LIMIT, maxSentences);
        int overlap = batchLimit > 1
                ? Math.min(WINDOW_OVERLAP, Math.max(1, batchLimit / 3))
                : 0;
        List<List<Cluster>> batches = pack(normal, batchLimit);
        List<List<Window>> giantWindows = new ArrayList<>();
        int windowCalls = 0;
        for (Cluster giant : giants) {
            List<Window> windows = windowsOf(giant, batchLimit, overlap);
            giantWindows.add(windows);
            windowCalls += windows.size();
        }
        int totalCalls = batches.size() + windowCalls;
        int batchNum = 1;
        List<List<Integer>> groups = new ArrayList<>();
        for (List<Cluster> batch : batches) {
            UserSentenceMergeResult result = call(batch, model, batchNum, totalCalls);
            if (!isValid(result, batch)) {
                return null;
            }
            groups.addAll(result.getGroups());
            batchNum++;
        }
        for (int i = 0; i < giants.size(); i++) {
            List<Window> windows = giantWindows.get(i);
            List<List<List<Integer>>> voted = new ArrayList<>();
            for (Window window : windows) {
                List<Cluster> view = List.of(window.view());
                UserSentenceMergeResult result = call(view, model, batchNum, totalCalls);
                if (!isValid(result, view)) {
                    return null;
                }
                voted.add(result.getGroups());
                batchNum++;
            }
            groups.addAll(reconcile(giants.get(i), windows, voted));
        }
        return groups;
    }

    private UserSentenceMergeResult call(
            List<Cluster> clusters,
            ResolvedLlmModel model,
            int batchNum,
            int totalBatches) {
        long startedAt = System.currentTimeMillis();
        try {
            String userPrompt = promptLoader.fillTemplate(
                    promptLoader.getUserSentenceMergeTemplate(),
                    "clusters",
                    formatClusters(clusters));
            ChatModel chatModel = chatModelFactory.chat(model, StructuredOutputContract.USER_SENTENCE_MERGE);
            String systemPrompt = outputNegotiator.composeSystemPrompt(
                    promptLoader.getSystemPromptUserSentenceMerge(),
                    model,
                    StructuredOutputContract.USER_SENTENCE_MERGE);
            ChatResponse response = chatModel.chat(ChatRequest.builder()
                    .messages(SystemMessage.from(systemPrompt), UserMessage.from(userPrompt))
                    .build());
            UserSentenceMergeResult parsed = objectMapper.readValue(
                    response.aiMessage().text(), UserSentenceMergeResult.class);
            ConversationAnalysisCallLog.record(
                    ConversationAnalysisCallLog.STAGE_SENTENCE_MERGE,
                    modelId(model),
                    1,
                    System.currentTimeMillis() - startedAt,
                    ConversationAnalysisCallLog.RESULT_OK,
                    batchNum,
                    totalBatches,
                    ConversationAnalysisCallLog.MODE_CHAT);
            return parsed;
        } catch (Exception ex) {
            ConversationAnalysisCallLog.record(
                    ConversationAnalysisCallLog.STAGE_SENTENCE_MERGE,
                    modelId(model),
                    1,
                    System.currentTimeMillis() - startedAt,
                    ConversationAnalysisCallLog.resultOf(ex),
                    batchNum,
                    totalBatches,
                    ConversationAnalysisCallLog.MODE_CHAT);
            if (ex instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(ex);
        }
    }

    static boolean isValid(UserSentenceMergeResult result, List<Cluster> clusters) {
        if (result == null || result.getGroups() == null || CollectionUtils.isEmpty(clusters)) {
            return false;
        }
        Map<Integer, Integer> clusterOf = new HashMap<>();
        Set<Integer> expected = new HashSet<>();
        for (int clusterIndex = 0; clusterIndex < clusters.size(); clusterIndex++) {
            for (IndexedSentence sentence : clusters.get(clusterIndex).sentences()) {
                expected.add(sentence.index());
                clusterOf.put(sentence.index(), clusterIndex);
            }
        }
        Set<Integer> seen = new HashSet<>();
        for (List<Integer> group : result.getGroups()) {
            if (CollectionUtils.isEmpty(group)) {
                return false;
            }
            Integer clusterId = null;
            Integer previous = null;
            for (Integer index : group) {
                if (index == null || !expected.contains(index) || !seen.add(index)) {
                    return false;
                }
                int owner = clusterOf.get(index);
                if (clusterId == null) {
                    clusterId = owner;
                } else if (clusterId != owner) {
                    return false;
                }
                if (previous != null && index != previous + 1) {
                    return false;
                }
                previous = index;
            }
        }
        return seen.equals(expected);
    }

    static String formatClusters(List<Cluster> clusters) {
        StringBuilder sb = new StringBuilder();
        for (int c = 0; c < clusters.size(); c++) {
            if (c > 0) {
                sb.append("\n\n");
            }
            sb.append("Cluster ").append(c + 1);
            Cluster cluster = clusters.get(c);
            for (int i = 0; i < cluster.sentences().size(); i++) {
                IndexedSentence sentence = cluster.sentences().get(i);
                sb.append('\n').append("[U").append(sentence.index()).append("] ").append(sentence.text());
                if (i >= cluster.shortAssistantGaps().size()) {
                    continue;
                }
                for (String gap : cluster.shortAssistantGaps().get(i)) {
                    sb.append("\n[AI-short]");
                    if (StringUtils.hasText(gap)) {
                        sb.append(' ').append(gap);
                    }
                }
            }
        }
        return sb.toString();
    }

    private static List<List<Cluster>> pack(List<Cluster> clusters, int limit) {
        List<List<Cluster>> batches = new ArrayList<>();
        List<Cluster> current = new ArrayList<>();
        int count = 0;
        for (Cluster cluster : clusters) {
            int size = cluster.sentences().size();
            if (!current.isEmpty() && (size > limit || count + size > limit)) {
                batches.add(current);
                current = new ArrayList<>();
                count = 0;
            }
            current.add(cluster);
            count += size;
        }
        if (!current.isEmpty()) {
            batches.add(current);
        }
        return batches;
    }

    private static List<Window> windowsOf(Cluster cluster, int batchLimit, int overlap) {
        int sentenceCount = cluster.sentences().size();
        int windowSize = Math.max(1, batchLimit);
        List<Window> windows = new ArrayList<>();
        int start = 0;
        while (start < sentenceCount) {
            int end = Math.min(start + windowSize, sentenceCount);
            List<IndexedSentence> sentences = List.copyOf(cluster.sentences().subList(start, end));
            List<List<String>> gaps = end - start <= 1
                    ? List.of()
                    : List.copyOf(cluster.shortAssistantGaps().subList(start, end - 1));
            windows.add(new Window(new Cluster(sentences, gaps), start, end));
            if (end == sentenceCount) {
                break;
            }
            int next = end - overlap;
            if (next <= start) {
                break;
            }
            start = next;
        }
        return windows;
    }

    /**
     * 重叠区里两次分组不一致的边界一律断开；非重叠区采用唯一一次的意见。
     */
    private static List<List<Integer>> reconcile(
            Cluster cluster,
            List<Window> windows,
            List<List<List<Integer>>> voted) {
        int sentenceCount = cluster.sentences().size();
        Boolean[] join = new Boolean[Math.max(0, sentenceCount - 1)];
        Map<Integer, Integer> localOf = new HashMap<>();
        for (int i = 0; i < sentenceCount; i++) {
            localOf.put(cluster.sentences().get(i).index(), i);
        }
        for (int w = 0; w < windows.size(); w++) {
            boolean[] windowJoin = new boolean[Math.max(0, sentenceCount - 1)];
            for (List<Integer> group : voted.get(w)) {
                for (int k = 1; k < group.size(); k++) {
                    Integer previous = localOf.get(group.get(k - 1));
                    Integer current = localOf.get(group.get(k));
                    if (previous != null && current != null && current == previous + 1) {
                        windowJoin[previous] = true;
                    }
                }
            }
            Window window = windows.get(w);
            for (int local = window.localStart(); local < window.localEnd() - 1; local++) {
                boolean vote = windowJoin[local];
                if (join[local] == null) {
                    join[local] = vote;
                } else if (join[local] != vote) {
                    join[local] = false;
                }
            }
        }
        List<List<Integer>> groups = new ArrayList<>();
        int i = 0;
        while (i < sentenceCount) {
            int end = i;
            while (end + 1 < sentenceCount && Boolean.TRUE.equals(join[end])) {
                end++;
            }
            List<Integer> group = new ArrayList<>();
            for (int k = i; k <= end; k++) {
                group.add(cluster.sentences().get(k).index());
            }
            groups.add(group);
            i = end + 1;
        }
        return groups;
    }

    private static String modelId(ResolvedLlmModel model) {
        return model == null ? null : model.getId();
    }

    private record Window(Cluster view, int localStart, int localEnd) {
    }
}
