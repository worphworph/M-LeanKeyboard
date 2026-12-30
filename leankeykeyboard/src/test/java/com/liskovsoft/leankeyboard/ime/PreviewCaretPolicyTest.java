package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class PreviewCaretPolicyTest {
    @Test public void preservesRealSpacesAndCursorIndex() {
        assertEquals("abc│def",EditorPreviewPolicy.preview("abc","def"));
        assertEquals(3,EditorPreviewPolicy.previewCursorIndex("abc"));
        assertEquals("abc │def",EditorPreviewPolicy.preview("abc ","def"));
        assertEquals(4,EditorPreviewPolicy.previewCursorIndex("abc "));
        assertEquals("abc│ def",EditorPreviewPolicy.preview("abc"," def"));
        assertEquals("a││b",EditorPreviewPolicy.preview("a│","b"));
        assertEquals(2,EditorPreviewPolicy.previewCursorIndex("a│"));
        assertEquals("",EditorPreviewPolicy.preview("",""));
        assertEquals(96,EditorPreviewPolicy.previewCursorIndex(new String(new char[110])));
    }
    @Test public void compactAdvanceScalesWithTvDensity() {
        for(float density:new float[]{1f,1.5f,2f,3f}) {
            PreviewCaretMetrics m=new PreviewCaretMetrics(density);
            assertTrue(m.sidePx>=1);
            assertEquals(m.sidePx*2+m.linePx,m.advancePx);
            assertTrue(m.advancePx/density<=4f);
            assertTrue(m.linePx/density<=1.5f);
        }
    }
    @Test public void privacyUnchanged() {
        assertFalse(EditorPreviewPolicy.allowsPreview(0x81,0));
        assertFalse(EditorPreviewPolicy.allowsPreview(1,0x1000000));
        assertFalse(EditorPreviewPolicy.allowsPreview(2,0));
    }
}
