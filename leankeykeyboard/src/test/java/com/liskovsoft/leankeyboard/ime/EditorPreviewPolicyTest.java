package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class EditorPreviewPolicyTest {
    @Test public void disabledSuggestionsStillPermitPassivePreview() {
        assertTrue(EditorPreviewPolicy.allowsPreview(0x80001, 0));
        assertFalse(EditorPreviewPolicy.allowsSuggestions(0x80001, 0));
        assertTrue(EditorPreviewPolicy.allowsSuggestions(0x01, 0));
    }
    @Test public void sensitiveAndUnknownEditorsNeverReadPreview() {
        for (int type : new int[]{0, 0x81, 0x91, 0xe1, 0x12, 2, 3, 4}) {
            assertFalse(EditorPreviewPolicy.allowsPreview(type, 0));
            assertFalse(EditorPreviewPolicy.allowsSuggestions(type, 0));
        }
        assertFalse(EditorPreviewPolicy.allowsPreview(1, 0x01000000));
        assertFalse(EditorPreviewPolicy.allowsPreview(1, 0, "password"));
        assertFalse(EditorPreviewPolicy.allowsPreview(1, 0, "PIN", "Enter secret"));
        assertFalse(EditorPreviewPolicy.allowsPreview(1, 0, "Kod weryfikacyjny"));
        assertTrue(EditorPreviewPolicy.allowsPreview(1, 0, "Address", "Search"));
    }
    @Test public void previewIsBoundedAndOneLine() {
        StringBuilder many = new StringBuilder();
        for(int i=0;i<250;i++) many.append('x');
        assertEquals(145, EditorPreviewPolicy.preview(many,many).length());
        assertEquals("a b│c d", EditorPreviewPolicy.preview("a\nb","c\td"));
        assertEquals("", EditorPreviewPolicy.preview(null,null));
        assertEquals("│abc", EditorPreviewPolicy.preview(null,"abc"));
    }
}
