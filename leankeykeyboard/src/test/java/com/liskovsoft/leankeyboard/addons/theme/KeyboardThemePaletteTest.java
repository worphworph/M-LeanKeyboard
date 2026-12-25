package com.liskovsoft.leankeyboard.addons.theme;
import org.junit.Test;
import static org.junit.Assert.*;
public final class KeyboardThemePaletteTest {
    @Test public void allFiveThemesUseExactNativeRolesAndReadableFocus() {
        int[][] rows={{0xff384248,0xff263238,0xff30c6b4,0xffeeeeee},
            {0xff1b1c1e,0xff1b1c1e,0xff3367d6,0xffeeeeee},
            {0xff1b1c1e,0xff1b1c1e,0xff7dc7c0,0xffeeeeee},
            {0xff202124,0xff1b1c1e,0xff51aaff,0xffeeeeee},
            {0xffbfbfbf,0xffbfbfbf,0xff7dc7c0,0xff171616}};
        for(int[] r:rows) {
            KeyboardThemePalette p=new KeyboardThemePalette(r[0],r[1],r[2],r[3],r[2],0xff30c6b4,0x26eeeeee,0x66eeeeee);
            assertEquals(r[0],p.keyboardBackground);
            assertNotEquals(r[0],p.cardBackground());
            for(int shift:new int[]{16,8,0}){
                int background=(r[0]>>>shift)&255, label=(r[3]>>>shift)&255;
                int surface=(p.cardBackground()>>>shift)&255;
                assertEquals((label*13+background*242+127)/255,surface);
                assertTrue(Math.abs(surface-background)<=13);
            }
            assertEquals(p.cardBackground(),p.headerBackground());
            assertEquals(p.focusedBackground(),p.focusedHeaderBackground());assertEquals(r[3],p.keyText);
            assertEquals(0x26eeeeee,p.cardStroke());assertEquals(0x26eeeeee,p.headerStroke());
            assertEquals(r[3],p.focusedStroke());
            assertEquals(r[2],p.headerActionAccent(0));assertEquals(0xff30c6b4,p.headerActionAccent(5));
            assertEquals(r[2],p.headerActionAccent(6));assertEquals(r[3],p.headerActionAccent(2));
            assertNotEquals(p.cardBackground(),p.focusedBackground());
            assertNotEquals(p.headerBackground(),p.focusedHeaderBackground());
            for(int action=0;action<8;action++){
                int accent=p.headerActionAccent(action),stroke=p.headerFocusedStroke(action);
                assertEquals(p.focusedStroke(),stroke);
                assertTrue(KeyboardThemePalette.contrast(stroke,p.focusedHeaderBackground())>=3.0);
                for(boolean focused:new boolean[]{false,true}){
                    int color=p.headerActionText(action,focused);
                    assertTrue(color==accent||color==p.keyText); // never a synthetic color
                    assertTrue(KeyboardThemePalette.contrast(color,
                            focused?p.focusedHeaderBackground():p.headerBackground())>=4.5);
                }
            }
            for(int surface:new int[]{p.cardBackground(),p.headerBackground(),p.focusedBackground(),p.focusedHeaderBackground()})
                assertTrue(KeyboardThemePalette.contrast(p.keyText,surface)>=4.5);
            assertTrue(KeyboardThemePalette.contrast(p.focusedStroke(),p.focusedBackground())>=3.0);
        }
    }
}
