package com.khankiddo.learning.knowledge;

import com.khankiddo.learning.dto.conversation.ActionCardDto;
import com.khankiddo.learning.dto.conversation.FamilyDistributionDto;
import com.khankiddo.learning.dto.conversation.PracticePromptDto;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 跨通道打分：语法家族 / 流利度策略 / 补位池竞争 Top1-3「本次最该改的说话习惯」。
 * 中文表达走独立知识卡通道，不参与本打分器。
 * 权重与进榜策略（{@link CardPolicy}：{@code normal} / {@code channel} / {@code backfill} / {@code rare}）
 * 全部以 {@code point-dictionary-v1.json} 为唯一真源，不在本类叠加外部补丁乘数或硬编码 pointId。
 */
public class HabitCardScorer {

    private static final String HEADLINE_PREFIX = "本次最该改：";
    private static final int MIN_HIT_COUNT = 2;
    private static final int MAX_EXAMPLES = 5;
    private static final int MAX_ACTION_CARDS = 3;
    private static final int MAX_CARDS_PER_CHANNEL_POLICY = 1;
    private static final double DEFAULT_RULE_FIXABILITY = 0.5;
    private static final double DEFAULT_SEVERITY_WEIGHT = 2.0;

    private final PointDictionary dictionary;

    public HabitCardScorer(PointDictionary dictionary) {
        this.dictionary = dictionary;
    }

    public HabitScoreResult score(HabitScoreInput input) {
        List<ResolvedHit> allHits = resolveHits(input);

        List<FamilyDistributionDto> familyDistribution = buildFamilyDistribution(allHits);
        CandidatePools pools = groupCandidates(allHits);
        List<ActionCardDto> actionCards = buildActionCards(pools);
        ActionCardDto topHabit = actionCards.isEmpty() ? null : actionCards.get(0);

        return new HabitScoreResult(topHabit, actionCards, familyDistribution);
    }

    private List<ResolvedHit> resolveHits(HabitScoreInput input) {
        List<ResolvedHit> resolved = new ArrayList<>();

        List<HabitScoreInput.ErrorHit> errorHits = input.errorHits();
        if (!CollectionUtils.isEmpty(errorHits)) {
            for (HabitScoreInput.ErrorHit hit : errorHits) {
                PointDefinition point = dictionary.resolveOrFallback(hit.pointId());
                String errorLevel = StringUtils.hasText(hit.errorLevel()) ? hit.errorLevel() : point.errorLevel();
                resolved.add(new ResolvedHit(
                        point,
                        hit.sentenceId(),
                        hit.originalSentence(),
                        hit.errorPoint(),
                        hit.suggestion(),
                        errorLevel));
            }
        }

        return resolved;
    }

    private List<FamilyDistributionDto> buildFamilyDistribution(List<ResolvedHit> allHits) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ResolvedHit hit : allHits) {
            counts.merge(hit.point().familyId(), 1, Integer::sum);
        }

        List<FamilyDistributionDto> distribution = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            FamilyDefinition family = dictionary.familiesById().get(entry.getKey());
            distribution.add(FamilyDistributionDto.builder()
                    .familyId(entry.getKey())
                    .titleZh(family != null ? family.titleZh() : null)
                    .channel(family != null ? family.channel() : null)
                    .count(entry.getValue())
                    .build());
        }
        return distribution;
    }

    private CandidatePools groupCandidates(List<ResolvedHit> allHits) {
        Map<String, List<ResolvedHit>> primaryGroups = new LinkedHashMap<>();
        Map<String, List<ResolvedHit>> backfillGroups = new LinkedHashMap<>();

        for (ResolvedHit hit : allHits) {
            PointDefinition point = hit.point();
            CardPolicy policy = point.cardPolicy();
            if (policy == CardPolicy.RARE) {
                continue;
            }
            String key = habitKey(point);
            if (policy == CardPolicy.BACKFILL) {
                backfillGroups.computeIfAbsent(key, k -> new ArrayList<>()).add(hit);
            } else {
                primaryGroups.computeIfAbsent(key, k -> new ArrayList<>()).add(hit);
            }
        }
        return new CandidatePools(primaryGroups, backfillGroups);
    }

    private String habitKey(PointDefinition point) {
        return switch (point.habitUnit()) {
            case FAMILY -> point.familyId();
            case LEAF -> point.pointId();
            case CHANNEL -> point.channel().name();
        };
    }

    private List<ActionCardDto> buildActionCards(CandidatePools pools) {
        List<ActionCardDto> primaryCandidates = buildCandidatesFromGroups(pools.primaryGroups());
        List<ActionCardDto> backfillCandidates = buildCandidatesFromGroups(pools.backfillGroups());

        Comparator<ActionCardDto> byScoreDesc = Comparator.comparingDouble(ActionCardDto::getScore).reversed();
        primaryCandidates.sort(byScoreDesc);
        backfillCandidates.sort(byScoreDesc);

        List<ActionCardDto> selected = new ArrayList<>();
        Map<PointChannel, Integer> channelPolicyPicked = new EnumMap<>(PointChannel.class);
        Set<String> coveredFamilyIds = new HashSet<>();

        for (ActionCardDto candidate : primaryCandidates) {
            if (selected.size() >= MAX_ACTION_CARDS) {
                break;
            }
            if (candidate.getCardPolicy() == CardPolicy.CHANNEL) {
                int picked = channelPolicyPicked.getOrDefault(candidate.getChannel(), 0);
                if (picked >= MAX_CARDS_PER_CHANNEL_POLICY) {
                    continue;
                }
                channelPolicyPicked.put(candidate.getChannel(), picked + 1);
            }
            selected.add(candidate);
            coveredFamilyIds.add(dictionary.require(candidate.getPointId()).familyId());
        }

        if (selected.size() < MAX_ACTION_CARDS) {
            for (ActionCardDto candidate : backfillCandidates) {
                if (selected.size() >= MAX_ACTION_CARDS) {
                    break;
                }
                String familyId = dictionary.require(candidate.getPointId()).familyId();
                if (coveredFamilyIds.contains(familyId)) {
                    continue;
                }
                selected.add(candidate);
                coveredFamilyIds.add(familyId);
            }
        }

        for (int i = 0; i < selected.size(); i++) {
            ActionCardDto card = selected.get(i);
            card.setRank(i + 1);
            if (card.getRank() == 1) {
                card.setHeadlineZh(HEADLINE_PREFIX + card.getHeadlineZh());
            }
        }
        return selected;
    }

    private List<ActionCardDto> buildCandidatesFromGroups(Map<String, List<ResolvedHit>> groups) {
        List<ActionCardDto> candidates = new ArrayList<>();
        for (Map.Entry<String, List<ResolvedHit>> entry : groups.entrySet()) {
            List<ResolvedHit> hits = entry.getValue();
            if (distinctSentenceCount(hits) < MIN_HIT_COUNT) {
                continue;
            }
            candidates.add(buildCard(entry.getKey(), hits));
        }
        return candidates;
    }

    private ActionCardDto buildCard(String habitKey, List<ResolvedHit> hits) {
        List<ResolvedHit> scoringHits = dedupeHitsBySentenceForScoring(hits);

        Map<String, Double> scoreByPoint = new LinkedHashMap<>();
        Map<String, Integer> countByPoint = new LinkedHashMap<>();
        double totalScore = 0.0;

        for (ResolvedHit hit : scoringHits) {
            PointDefinition point = hit.point();
            double contribution = contributionOf(hit);
            totalScore += contribution;
            scoreByPoint.merge(point.pointId(), contribution, Double::sum);
            countByPoint.merge(point.pointId(), 1, Integer::sum);
        }

        String tipPointId = pickHighestScoringPointId(scoreByPoint, countByPoint, true);
        PointDefinition tipPoint = dictionary.require(tipPointId);

        CardCopy copy = resolveCardCopy(tipPoint);

        List<ResolvedHit> orderedHits = orderHitsForDisplay(hits, tipPointId);
        List<ActionCardDto.ExampleDto> examples = buildExamples(orderedHits);

        List<ActionCardDto.SiblingPointDto> siblingPoints = null;
        if (tipPoint.habitUnit() == HabitUnit.FAMILY) {
            siblingPoints = new ArrayList<>();
            for (Map.Entry<String, Integer> entry : countByPoint.entrySet()) {
                if (entry.getKey().equals(tipPointId)) {
                    continue;
                }
                PointDefinition sibling = dictionary.require(entry.getKey());
                siblingPoints.add(ActionCardDto.SiblingPointDto.builder()
                        .pointId(entry.getKey())
                        .titleZh(sibling.titleZh())
                        .errorCount(entry.getValue())
                        .build());
            }
        }

        ResolvedHit firstEvidence = orderedHits.get(0);
        PracticePromptDto practicePrompt = PracticePromptDto.builder()
                .originalSentence(firstEvidence.originalSentence())
                .targetSentence(resolveTargetSentence(firstEvidence))
                .coachingZh(resolveActionHintZh(tipPoint))
                .build();

        return ActionCardDto.builder()
                .channel(tipPoint.channel())
                .cardKind(tipPoint.cardKind())
                .cardPolicy(tipPoint.cardPolicy())
                .habitKey(habitKey)
                .pointId(tipPointId)
                .headlineZh(copy.headlineZh())
                .titleZh(copy.titleZh())
                .whyZh(copy.whyZh())
                .errorCount(scoringHits.size())
                .score(totalScore)
                .examples(examples)
                .siblingPoints(siblingPoints)
                .actionHintZh(resolveActionHintZh(tipPoint))
                .practicePrompt(practicePrompt)
                .build();
    }

    private double contributionOf(ResolvedHit hit) {
        PointDefinition point = hit.point();
        return severityWeight(hit.errorLevel()) * point.impactWeight() * fixabilityPrime(point);
    }

    private static int distinctSentenceCount(List<ResolvedHit> hits) {
        if (CollectionUtils.isEmpty(hits)) {
            return 0;
        }
        Set<String> seenSentenceIds = new HashSet<>();
        int count = 0;
        for (ResolvedHit hit : hits) {
            if (StringUtils.hasText(hit.sentenceId())) {
                if (seenSentenceIds.add(hit.sentenceId().trim())) {
                    count++;
                }
            } else {
                count++;
            }
        }
        return count;
    }

    /**
     * 同句内同一 habitKey 按句去重计分：同一非空 {@code sentenceId} 仅保留单条贡献分最高者
     * （同分优先非兜底细叶子）；{@code sentenceId} 为空的命中按独立条目保留。
     */
    private List<ResolvedHit> dedupeHitsBySentenceForScoring(List<ResolvedHit> hits) {
        Map<String, ResolvedHit> bestByBucket = new LinkedHashMap<>();
        int unnamedIdx = 0;
        for (ResolvedHit hit : hits) {
            String bucket = StringUtils.hasText(hit.sentenceId())
                    ? "s:" + hit.sentenceId().trim()
                    : "u:" + (unnamedIdx++);
            ResolvedHit existing = bestByBucket.get(bucket);
            if (existing == null || isBetterScoringHit(hit, existing)) {
                bestByBucket.put(bucket, hit);
            }
        }
        return new ArrayList<>(bestByBucket.values());
    }

    private boolean isBetterScoringHit(ResolvedHit candidate, ResolvedHit current) {
        double candidateScore = contributionOf(candidate);
        double currentScore = contributionOf(current);
        if (Double.compare(candidateScore, currentScore) != 0) {
            return candidateScore > currentScore;
        }
        return !isCatchAllLeaf(candidate.point()) && isCatchAllLeaf(current.point());
    }

    private static List<ActionCardDto.ExampleDto> buildExamples(List<ResolvedHit> orderedHits) {
        List<ActionCardDto.ExampleDto> examples = new ArrayList<>();
        Set<String> seenSentenceIds = new HashSet<>();
        for (ResolvedHit hit : orderedHits) {
            if (examples.size() >= MAX_EXAMPLES) {
                break;
            }
            if (StringUtils.hasText(hit.sentenceId()) && !seenSentenceIds.add(hit.sentenceId().trim())) {
                continue;
            }
            examples.add(ActionCardDto.ExampleDto.builder()
                    .sentenceId(hit.sentenceId())
                    .originalSentence(hit.originalSentence())
                    .errorPoint(hit.errorPoint())
                    .suggestion(hit.suggestion())
                    .build());
        }
        return examples;
    }

    /**
     * 选代表叶子：优先非兜底（非 {@code *_OTHER}、非家族 otherPointId、非 WORD_FORM_POS）；
     * 若全是兜底则退回分数最高者。
     */
    private String pickHighestScoringPointId(
            Map<String, Double> scoreByPoint,
            Map<String, Integer> countByPoint,
            boolean preferNonCatchAll) {
        Comparator<Map.Entry<String, Double>> byScoreThenCount =
                Comparator.<Map.Entry<String, Double>>comparingDouble(Map.Entry::getValue)
                        .thenComparingInt(entry -> countByPoint.getOrDefault(entry.getKey(), 0));

        if (preferNonCatchAll) {
            return scoreByPoint.entrySet().stream()
                    .filter(entry -> !isCatchAllLeaf(dictionary.require(entry.getKey())))
                    .max(byScoreThenCount)
                    .map(Map.Entry::getKey)
                    .orElseGet(() -> pickHighestScoringPointId(scoreByPoint, countByPoint, false));
        }
        return scoreByPoint.entrySet().stream()
                .max(byScoreThenCount)
                .map(Map.Entry::getKey)
                .orElseThrow();
    }

    private boolean isCatchAllLeaf(PointDefinition point) {
        if ("WORD_FORM_POS".equals(point.pointId()) || point.pointId().endsWith("_OTHER")) {
            return true;
        }
        FamilyDefinition family = dictionary.familiesById().get(point.familyId());
        return family != null
                && StringUtils.hasText(family.otherPointId())
                && family.otherPointId().equals(point.pointId());
    }

    /**
     * 家族卡：大标题始终用家族名（习惯粒度）；有可教细叶子时副文写「其中可先练」。
     * 非家族卡（leaf/channel）仍用代表点自身文案。
     */
    private CardCopy resolveCardCopy(PointDefinition tipPoint) {
        if (tipPoint.habitUnit() != HabitUnit.FAMILY) {
            return new CardCopy(resolveTopTitleZh(tipPoint), tipPoint.titleZh(), resolveWhyZh(tipPoint));
        }
        FamilyDefinition family = dictionary.familiesById().get(tipPoint.familyId());
        if (family == null) {
            return new CardCopy(resolveTopTitleZh(tipPoint), tipPoint.titleZh(), resolveWhyZh(tipPoint));
        }

        String familyHeadline = family.titleZh() + "容易用错";
        if (isCatchAllLeaf(tipPoint)) {
            return new CardCopy(familyHeadline, family.titleZh(), resolveWhyZh(tipPoint));
        }
        String whySuffix = StringUtils.hasText(tipPoint.whyZh()) ? "。" + tipPoint.whyZh() : "";
        return new CardCopy(
                familyHeadline,
                family.titleZh(),
                "其中可先练：" + tipPoint.titleZh() + whySuffix);
    }

    private String resolveTopTitleZh(PointDefinition point) {
        return StringUtils.hasText(point.topTitleZh()) ? point.topTitleZh() : point.titleZh();
    }

    private String resolveWhyZh(PointDefinition point) {
        return StringUtils.hasText(point.whyZh()) ? point.whyZh() : "";
    }

    private String resolveActionHintZh(PointDefinition point) {
        if (StringUtils.hasText(point.actionHintZh())) {
            return point.actionHintZh();
        }
        return switch (point.channel()) {
            case FLUENCY -> "按策略把这句再说一遍";
            case LEXICAL -> "用目标说法重说一句";
            default -> "用纠正句重说一句";
        };
    }

    private static List<ResolvedHit> orderHitsForDisplay(List<ResolvedHit> hits, String tipPointId) {
        List<ResolvedHit> tipFirst = new ArrayList<>();
        List<ResolvedHit> rest = new ArrayList<>();
        for (ResolvedHit hit : hits) {
            if (tipPointId.equals(hit.point().pointId())) {
                tipFirst.add(hit);
            } else {
                rest.add(hit);
            }
        }
        tipFirst.addAll(rest);
        return tipFirst;
    }

    private record CandidatePools(
            Map<String, List<ResolvedHit>> primaryGroups,
            Map<String, List<ResolvedHit>> backfillGroups
    ) {
    }

    private record CardCopy(String headlineZh, String titleZh, String whyZh) {
    }

    private String resolveTargetSentence(ResolvedHit hit) {
        if (StringUtils.hasText(hit.suggestion())) {
            return hit.suggestion();
        }
        String errorPoint = hit.errorPoint();
        if (StringUtils.hasText(errorPoint) && errorPoint.contains("→")) {
            String[] parts = errorPoint.split("→", 2);
            return parts[1].trim();
        }
        return errorPoint;
    }

    private static double severityWeight(String errorLevel) {
        if (!StringUtils.hasText(errorLevel)) {
            return DEFAULT_SEVERITY_WEIGHT;
        }
        return switch (errorLevel.trim().toUpperCase()) {
            case "FATAL" -> 3.0;
            case "BASIC" -> 2.0;
            case "NATURAL" -> 1.5;
            case "STYLE" -> 1.0;
            default -> DEFAULT_SEVERITY_WEIGHT;
        };
    }

    private double fixabilityPrime(PointDefinition point) {
        if (point.channel() != PointChannel.RULE) {
            return 1.0;
        }
        if (point.fixability() != null) {
            return point.fixability();
        }
        FamilyDefinition family = dictionary.familiesById().get(point.familyId());
        if (family != null && family.fixability() != null) {
            return family.fixability();
        }
        return DEFAULT_RULE_FIXABILITY;
    }

    private record ResolvedHit(
            PointDefinition point,
            String sentenceId,
            String originalSentence,
            String errorPoint,
            String suggestion,
            String errorLevel
    ) {
    }

    /**
     * 打分结果：{@code topHabit} 即 rank1（若无候选，则为 {@code null}，{@code actionCards} 为空）。
     */
    public record HabitScoreResult(
            ActionCardDto topHabit,
            List<ActionCardDto> actionCards,
            List<FamilyDistributionDto> familyDistribution
    ) {
    }
}
