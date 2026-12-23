package com.liskovsoft.leankeyboard.ime;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class WordDeleteRangeTest {
    @Test public void deletesOneWordOnly() {
        assertEquals(4, WordDeleteRange.charsToDelete("ala żółw"));
        assertEquals(6, WordDeleteRange.charsToDelete("ala żółw  "));
        assertEquals(3, WordDeleteRange.charsToDelete("one two"));
        assertEquals(3, WordDeleteRange.charsToDelete("one\nnew"));
    }
    @Test public void neverCrossesLineBreak() {
        assertEquals(0, WordDeleteRange.charsToDelete("one\n"));
        assertEquals(2, WordDeleteRange.charsToDelete("one\n  "));
        assertEquals(3, WordDeleteRange.lineBefore("one\r\nabc"));
        assertEquals(0, WordDeleteRange.lineBefore("one\n"));
        assertEquals(3, WordDeleteRange.lineAfter("abc\nnext"));
        assertEquals(0, WordDeleteRange.lineAfter("\r\nnext"));
        assertEquals(4, WordDeleteRange.lineBefore("żółw"));
    }
    @Test public void handlesEmptyAndUnicode() {
        assertEquals(0, WordDeleteRange.charsToDelete(""));
        assertEquals(3, WordDeleteRange.charsToDelete("   "));
        assertEquals(2, WordDeleteRange.charsToDelete("word 😀"));
    }
}
