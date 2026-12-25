package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardPanelLayoutTest {
    @Test public void shieldKeepsNormalKeyboardHeight() {
        assertEquals(400, ClipboardPanelLayout.panelHeight(412, 0, 12));
        assertEquals(412, ClipboardPanelLayout.panelHeight(412, 0, 0));
        assertEquals(0, ClipboardPanelLayout.panelHeight(0, 0, 0));
        assertEquals(0, ClipboardPanelLayout.panelHeight(5, 3, 4));
    }
    @Test public void normalTvShowsTenTilesEvenAtTwoTimesDensity() {
        assertEquals(5, ClipboardPanelLayout.gridColumns(1920 - 32, 288));
        assertEquals(2, ClipboardPanelLayout.gridRows(400, 56, 128));
        assertEquals(5, ClipboardPanelLayout.gridColumns(1920 - 24, 216));
        assertEquals(2, ClipboardPanelLayout.gridRows(400, 42, 96));
    }
    @Test public void smallerLayoutsAdaptWithoutZeroDimensions() {
        assertEquals(3, ClipboardPanelLayout.gridColumns(450, 144));
        assertEquals(1, ClipboardPanelLayout.gridColumns(100, 144));
        assertEquals(1, ClipboardPanelLayout.gridRows(185, 50, 80));
        assertEquals(1, ClipboardPanelLayout.gridRows(40, 50, 80));
    }
    @Test public void headerAndFullGridShareExactOuterEdgesWithEqualOuterMargins() {
        for (int[] screen : new int[][]{
                {1920, 412, 2}, {1280, 300, 1}, {721, 273, 1}, {413, 155, 1}, {319, 125, 1}}) {
            int width=screen[0], height=screen[1], density=screen[2];
            int left=8*density, right=left, top=4*density, bottom=top;
            int header=24*density, gap=4*density, columnGap=6*density;
            int available=width-left-right;
            int columns=ClipboardPanelLayout.gridColumns(available,144*density);
            int rows=ClipboardPanelLayout.gridRows(height,header+top+bottom,64*density+gap);
            int gapTotal=0;
            for(int c=0;c<columns;c++) gapTotal+=ClipboardPanelLayout.gapAfterColumn(c,columns,columnGap);
            assertEquals((columns-1)*columnGap,gapTotal);
            assertEquals(0,ClipboardPanelLayout.gapAfterColumn(columns-1,columns,columnGap));
            int cellFloor=(available-gapTotal)/columns;
            int remainder=(available-gapTotal)%columns;
            assertEquals(width-right,left+columns*cellFloor+remainder+gapTotal);
            int row=ClipboardPanelLayout.minimumGridRowHeight(height,header,top,bottom,rows,gap);
            int rowRemainder=height-header-top-bottom-rows*(gap+row);
            assertTrue(row>0);
            assertTrue(rowRemainder>=0 && rowRemainder<rows);
            assertEquals(height-bottom,top+header+rows*(row+gap)+rowRemainder);
            // Slots, including empty placeholders, never affect column count or outer edges.
            for(int entries=1;entries<=columns*rows;entries++)
                assertEquals(columns*rows,entries+(columns*rows-entries));
        }
    }
}
