package com.khankiddo.learning.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextSupportTest {

    @Test
    void trimToNull_blankBecomesNull() {
        assertNull(TextSupport.trimToNull(null));
        assertNull(TextSupport.trimToNull("  "));
        assertEquals("hi", TextSupport.trimToNull("  hi  "));
    }

    @Test
    void nullToEmpty_preservesNonNullAndConvertsNull() {
        assertEquals("", TextSupport.nullToEmpty(null));
        assertEquals("  ", TextSupport.nullToEmpty("  "));
        assertEquals("hi", TextSupport.nullToEmpty("hi"));
    }

    @Test
    void trimToEmpty_blanksBecomeEmptyAndTrims() {
        assertEquals("", TextSupport.trimToEmpty(null));
        assertEquals("", TextSupport.trimToEmpty("   "));
        assertEquals("hi", TextSupport.trimToEmpty("  hi  "));
    }

    @Test
    void truncate_respectsMaxCharsAndNull() {
        assertNull(TextSupport.truncate(null, 5));
        assertEquals("hello", TextSupport.truncate("hello", 5));
        assertEquals("hello", TextSupport.truncate("hello", 0));
        assertEquals("hel", TextSupport.truncate("hello", 3));
    }

    @Test
    void stripTrailingSlashes_trimsAndStripsRepeatedSlashes() {
        assertEquals("", TextSupport.stripTrailingSlashes(null));
        assertEquals("", TextSupport.stripTrailingSlashes("   "));
        assertEquals("https://example.com", TextSupport.stripTrailingSlashes(" https://example.com/// "));
        assertEquals("https://example.com/v1", TextSupport.stripTrailingSlashes("https://example.com/v1"));
    }

    @Test
    void normalizeKey_stripsPunctuationAndLowercases() {
        assertEquals("look forward to see", TextSupport.normalizeKey("Look forward to see!"));
        assertEquals("", TextSupport.normalizeKey("   "));
    }

    @Test
    void hasSubstantiveDiff_ignoresCaseAndPunctuation() {
        assertFalse(TextSupport.hasSubstantiveDiff("Happy!", "happy"));
        assertTrue(TextSupport.hasSubstantiveDiff("paper", "document"));
        assertFalse(TextSupport.hasSubstantiveDiff(null, "x"));
    }
}
