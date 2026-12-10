package forge.assets;

import com.badlogic.gdx.graphics.g2d.BitmapFont.BitmapFontData;
import com.badlogic.gdx.graphics.g2d.BitmapFont.Glyph;
import org.testng.Assert;
import org.testng.annotations.Test;

/**
 * The arithmetic behind the bold and italic styles of FSkinFont, which needs no GL context.
 * TFR engine merge 12.09 (round 1133): upstream's test (#13137) still called the API of an earlier draft
 * (extraWidth(size, height), accumulateYRange, shearVertices without a start) and upstream compiles no mobile
 * tests; TFR's pom does, so the asserts were moved to the class as it shipped (extraWidth with the ink above and
 * below, accumulateInk, shearVertices(vertices, start, count, baselineY, skew)).
 */
public class FSkinFontStyleTest {
    private static final float EPS = 0.0001f;

    @Test
    public void flagsMatchStyle() {
        Assert.assertFalse(FSkinFontStyle.REGULAR.isBold());
        Assert.assertFalse(FSkinFontStyle.REGULAR.isItalic());
        Assert.assertTrue(FSkinFontStyle.BOLD.isBold());
        Assert.assertFalse(FSkinFontStyle.BOLD.isItalic());
        Assert.assertFalse(FSkinFontStyle.ITALIC.isBold());
        Assert.assertTrue(FSkinFontStyle.ITALIC.isItalic());
        Assert.assertTrue(FSkinFontStyle.BOLD_ITALIC.isBold());
        Assert.assertTrue(FSkinFontStyle.BOLD_ITALIC.isItalic());
    }

    @Test
    public void ofCombinesFlags() {
        Assert.assertSame(FSkinFontStyle.of(false, false), FSkinFontStyle.REGULAR);
        Assert.assertSame(FSkinFontStyle.of(true, false), FSkinFontStyle.BOLD);
        Assert.assertSame(FSkinFontStyle.of(false, true), FSkinFontStyle.ITALIC);
        Assert.assertSame(FSkinFontStyle.of(true, true), FSkinFontStyle.BOLD_ITALIC);
    }

    @Test
    public void boldOffsetGrowsWithSizeButNeverVanishes() {
        Assert.assertEquals(FSkinFontStyle.boldOffset(8), 0.6f, EPS);
        Assert.assertEquals(FSkinFontStyle.boldOffset(40), 1.4f, EPS);
        Assert.assertTrue(FSkinFontStyle.boldOffset(60) > FSkinFontStyle.boldOffset(30));
    }

    @Test
    public void regularHasNoExtraWidth() {
        Assert.assertEquals(FSkinFontStyle.REGULAR.extraWidth(20, 8, 2), 0f, EPS);
    }

    @Test
    public void overhangsOnlyForItalic() {
        Assert.assertEquals(FSkinFontStyle.ITALIC.leftOverhang(2), FSkinFontStyle.ITALIC_SKEW * 2, EPS);
        Assert.assertEquals(FSkinFontStyle.ITALIC.rightOverhang(8), FSkinFontStyle.ITALIC_SKEW * 8, EPS);
        Assert.assertEquals(FSkinFontStyle.ITALIC.leftOverhang(-3), 0f, EPS);
        Assert.assertEquals(FSkinFontStyle.BOLD.leftOverhang(2), 0f, EPS);
        Assert.assertEquals(FSkinFontStyle.BOLD.rightOverhang(8), 0f, EPS);
    }

    @Test
    public void extraWidthAddsBoldAndItalic() {
        final float bold = FSkinFontStyle.boldOffset(20);
        final float italic = FSkinFontStyle.ITALIC_SKEW * (8 + 2);
        Assert.assertEquals(FSkinFontStyle.BOLD.extraWidth(20, 8, 2), bold, EPS);
        Assert.assertEquals(FSkinFontStyle.ITALIC.extraWidth(20, 8, 2), italic, EPS);
        Assert.assertEquals(FSkinFontStyle.BOLD_ITALIC.extraWidth(20, 8, 2), bold + italic, EPS);
    }

    private static BitmapFontData fontData(final boolean flipped) {
        //one visible glyph 12 high whose ink reaches 10 above the baseline and 2 below it, and a blank space
        final BitmapFontData data = new BitmapFontData();
        data.ascent = 0;
        data.capHeight = 10;
        data.scaleY = 1;
        final Glyph a = new Glyph();
        a.width = 5;
        a.height = 12;
        a.yoffset = flipped ? 0 : -12;
        data.setGlyph('a', a);
        final Glyph space = new Glyph();
        space.width = 0;
        space.height = 0;
        data.setGlyph(' ', space);
        return data;
    }

    @Test
    public void inkCoversTheGlyphsAboveAndBelowTheBaseline() {
        for (final boolean flipped : new boolean[] {false, true}) {
            final float[] ink = {0, 0};
            FSkinFontStyle.accumulateInk(fontData(flipped), flipped, " a ", 0, 3, ink);
            Assert.assertEquals(ink[0], 10f, EPS, "above, flipped=" + flipped);
            Assert.assertEquals(ink[1], 2f, EPS, "below, flipped=" + flipped);
        }
    }

    @Test
    public void inkOfBlanksStaysEmpty() {
        final float[] ink = {0, 0};
        FSkinFontStyle.accumulateInk(fontData(false), false, "  ", 0, 2, ink);
        Assert.assertEquals(ink[0], 0f, EPS);
        Assert.assertEquals(ink[1], 0f, EPS);
    }

    @Test
    public void shearLeansTopRightAroundTheBaselineWhenYPointsDown() {
        //a corner above the baseline (smaller y) moves right, below it moves left, on it stays
        final float[] v = new float[15];
        v[0] = 5; v[1] = 0;  //top
        v[5] = 5; v[6] = 10; //baseline
        v[10] = 5; v[11] = 20; //bottom
        FSkinFontStyle.shearVertices(v, 0, 15, 10, FSkinFontStyle.ITALIC_SKEW);
        Assert.assertEquals(v[0], 5 + 2f, EPS);
        Assert.assertEquals(v[5], 5f, EPS);
        Assert.assertEquals(v[10], 5 - 2f, EPS);
        //y, color and texture coordinates are not touched
        Assert.assertEquals(v[1], 0f, EPS);
        Assert.assertEquals(v[11], 20f, EPS);
    }

    @Test
    public void shearWithNegativeSkewLeansTopRightWhenYPointsUp() {
        final float[] v = new float[10];
        v[0] = 5; v[1] = 20; //top when y points up
        v[5] = 5; v[6] = 0;  //bottom
        FSkinFontStyle.shearVertices(v, 0, 10, 10, -FSkinFontStyle.ITALIC_SKEW);
        Assert.assertEquals(v[0], 5 + 2f, EPS);
        Assert.assertEquals(v[5], 5 - 2f, EPS);
    }

    @Test
    public void shearOnlyTouchesTheGivenRange() {
        final float[] v = new float[15];
        v[0] = 5; v[1] = 0;  //before the start: left alone
        v[5] = 5; v[6] = 0;
        v[10] = 5; v[11] = 0; //beyond the count: left alone
        FSkinFontStyle.shearVertices(v, 5, 5, 10, FSkinFontStyle.ITALIC_SKEW);
        Assert.assertEquals(v[0], 5f, EPS);
        Assert.assertEquals(v[5], 7f, EPS);
        Assert.assertEquals(v[10], 5f, EPS);
    }
}
