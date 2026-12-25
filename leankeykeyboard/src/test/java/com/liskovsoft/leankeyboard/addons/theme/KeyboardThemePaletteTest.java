package com.liskovsoft.leankeyboard.addons.theme;
import org.junit.Test;
import static org.junit.Assert.*;
public final class KeyboardThemePaletteTest {
    @Test public void allFiveThemeSurfacesHaveContrast() {
        int[][] rows={{0xff384248,0xff263238,0xff30c6b4,0xffeeeeee},
            {0xff1b1c1e,0xff1b1c1e,0xff3367d6,0xffeeeeee},
            {0xff1b1c1e,0xff1b1c1e,0xff7dc7c0,0xffeeeeee},
            {0xff202124,0xff1b1c1e,0xff51aaff,0xffeeeeee},
            {0xffbfbfbf,0xffbfbfbf,0xff7dc7c0,0xff171616}};
        for(int[] r:rows) {
            KeyboardThemePalette p=new KeyboardThemePalette(r[0],r[1],r[2],r[3],r[2],0x26eeeeee,0x66eeeeee);
            assertEquals(r[0],p.keyboardBackground);
            assertEquals(r[3],p.keyText);
            assertEquals(r[2],p.linkedSelectionStroke());
            assertEquals(r[3],p.focusedStroke());
            double cardContrast=KeyboardThemePalette.contrast(p.keyboardBackground,p.cardBackground());
            double footerContrast=KeyboardThemePalette.contrast(p.keyboardBackground,p.footerBackground());
            assertTrue(cardContrast>=1.1 && cardContrast<=1.3);
            assertTrue(footerContrast>=1.2 && footerContrast<=1.45);
            assertTrue(footerContrast>cardContrast);
            assertNotEquals(p.cardBackground(),p.footerBackground());
            if(r[0]==0xff1b1c1e){
                assertEquals(0xff2c2c2e,p.cardBackground());
                assertEquals(0xff343536,p.footerBackground());
            }
            assertNotEquals(p.cardBackground(),p.focusedBackground());
            assertNotEquals(p.footerBackground(),p.focusedFooterBackground());
            for(boolean editor:new boolean[]{false,true}) for(boolean focused:new boolean[]{false,true})
                assertTrue(KeyboardThemePalette.contrast(p.footerActionText(editor,focused),
                    focused?p.focusedFooterBackground():p.footerBackground())>=4.5);
            for(int surface:new int[]{p.cardBackground(),p.footerBackground(),p.focusedBackground(),p.focusedFooterBackground()})
                assertTrue(KeyboardThemePalette.contrast(p.keyText,surface)>=4.5);
        }
    }
}
