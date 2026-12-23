package com.khankiddo.learning.reading.service;

import com.khankiddo.learning.reading.parser.EpubHtmlSanitizer;
import com.khankiddo.learning.reading.parser.ParsedReadingChapter;
import com.khankiddo.learning.reading.parser.ParsedReadingDocument;

import java.util.List;

/**
 * 提供内置精选英文短篇示例书，便于用户无 EPUB 文件时快速体验精读、查词与收藏成长卡。
 */
public final class ReadingSampleBookFactory {

    private ReadingSampleBookFactory() {
    }

    public static ParsedReadingDocument createSampleBook() {
        String ch1Html = """
                <h2>Chapter 1 · The Habit of Quiet Observation</h2>
                <p>Most people move through familiar streets on autopilot, letting dozens of small details slip past unnoticed. Yet the sharpest writers and thinkers share a disarmingly simple habit: they slow down long enough to look twice.</p>
                <p>When you pause at a corner café and watch how rain gathers on a brass awning, ordinary moments begin to yield unexpected precision. Instead of calling a sky merely “gray,” you notice the pewter sheen before dusk, or the way streetlights smear across wet cobblestones.</p>
                <blockquote>Attention is rarely about dramatic effort; more often, it is a willingness to stay curious a few seconds longer than convenience demands.</blockquote>
                <p>Over time, this quiet discipline spills over into how we read and speak. A single well-chosen verb can carry an entire scene on its shoulders, whereas vague adjectives leave the reader drifting.</p>
                """.trim();

        String ch2Html = """
                <h2>Chapter 2 · Learning Phrases in Living Context</h2>
                <p>Memorizing isolated words from a sterile list often leaves learners tongue-tied in real conversation. A word rarely travels alone; it keeps company with certain prepositions, rhythms, and subtle shades of tone.</p>
                <p>Consider how differently the phrase <em>take a toll on</em> lands compared with a dry synonym like <em>harm</em>. You feel the gradual weight accumulating over weeks or years, whether from sleepless nights or unspoken tension.</p>
                <p>When you encounter an unfamiliar expression inside a story you genuinely care about, the surrounding narrative acts as an anchor. Weeks later, recalling that single rainy paragraph is often enough to bring the whole phrase back to life.</p>
                """.trim();

        int words1 = EpubHtmlSanitizer.countWords(ch1Html.replaceAll("<[^>]+>", " "));
        int words2 = EpubHtmlSanitizer.countWords(ch2Html.replaceAll("<[^>]+>", " "));
        return new ParsedReadingDocument(
                "The Art of Quiet Observation",
                "Khan Kiddo Editorial",
                "epub",
                List.of(
                        new ParsedReadingChapter("Chapter 1 · The Habit of Quiet Observation", ch1Html, words1),
                        new ParsedReadingChapter("Chapter 2 · Learning Phrases in Living Context", ch2Html, words2)
                ),
                words1 + words2
        );
    }
}
