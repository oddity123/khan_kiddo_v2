package com.khankiddo.learning.conversation;

import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按校验通过的下标组拼接用户原句。除「孤立句号 + 后段小写」外不改大小写和标点。
 */
public final class UserSentenceMergeJoiner {

    private UserSentenceMergeJoiner() {
    }

    public static List<String> apply(List<String> sentences, List<List<Integer>> groups) {
        if (CollectionUtils.isEmpty(sentences)) {
            return List.of();
        }
        Map<Integer, List<Integer>> mergedFrom = new HashMap<>();
        Set<Integer> skip = new HashSet<>();
        if (!CollectionUtils.isEmpty(groups)) {
            for (List<Integer> group : groups) {
                if (CollectionUtils.isEmpty(group) || group.size() < 2) {
                    continue;
                }
                mergedFrom.put(group.get(0), group);
                for (int i = 1; i < group.size(); i++) {
                    skip.add(group.get(i));
                }
            }
        }
        List<String> merged = new ArrayList<>();
        for (int i = 0; i < sentences.size(); i++) {
            if (skip.contains(i)) {
                continue;
            }
            List<Integer> group = mergedFrom.get(i);
            if (group == null) {
                merged.add(sentences.get(i));
                continue;
            }
            List<String> parts = new ArrayList<>();
            for (Integer index : group) {
                parts.add(sentences.get(index));
            }
            merged.add(joinParts(parts));
        }
        return merged;
    }

    static String joinParts(List<String> parts) {
        if (CollectionUtils.isEmpty(parts)) {
            return "";
        }
        String joined = parts.get(0);
        for (int i = 1; i < parts.size(); i++) {
            String next = parts.get(i);
            if (UserUtteranceSplitSupport.isIsolatedTerminalPeriod(joined) && startsWithAsciiLower(next)) {
                joined = joined.substring(0, joined.length() - 1).stripTrailing() + " " + next;
            } else {
                joined = joined + " " + next;
            }
        }
        return joined;
    }

    private static boolean startsWithAsciiLower(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        char first = text.charAt(0);
        return first >= 'a' && first <= 'z';
    }
}
