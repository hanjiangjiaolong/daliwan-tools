package com.daliwan.tool.core.doc;

import org.junit.jupiter.api.Test;
import stirling.software.officeconvert.extract.Glyph;
import stirling.software.officeconvert.extract.PageData;
import stirling.software.officeconvert.extract.PageGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WatermarkFilterTest {

    private static final float WATERMARK_SIZE = 55f;
    private static final float BODY_SIZE = 30f;

    private static Glyph glyph(char ch, float size) {
        String text = String.valueOf(ch);
        return new Glyph(text, 0f, size, 0f, size, size * 0.8f, size * 0.2f,
                null, 0, 0, size * 0.3f, false, false);
    }

    /** 模拟「京东报价单」式水印：七个字反复出现。 */
    private static List<Glyph> watermark(int count) {
        char[] bag = {'元', '报', '件', '价', '东', '京', '器'};
        List<Glyph> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            out.add(glyph(bag[i % bag.length], WATERMARK_SIZE));
        }
        return out;
    }

    /** 模拟正文：字符各不相同。 */
    private static List<Glyph> body(int count) {
        List<Glyph> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            out.add(glyph((char) ('\u4e00' + i % 20000), BODY_SIZE));
        }
        return out;
    }

    private static PageData page(List<Glyph> glyphs) {
        return new PageData(0, 595f, 842f, 0, glyphs, List.of(), List.of(),
                new PageGraphics(List.of(), List.of(), List.of(), List.of()), List.of(), 0);
    }

    @Test
    void detectsWholeTierOfRepeatedGlyphs() {
        List<Glyph> all = new ArrayList<>(watermark(1750));
        all.addAll(body(5000));

        WatermarkFilter.Verdict verdict = WatermarkFilter.detect(all);

        assertTrue(verdict.applied());
        assertEquals(List.of(WATERMARK_SIZE), verdict.sizes());
        assertTrue(verdict.covers(WATERMARK_SIZE));
        assertFalse(verdict.covers(BODY_SIZE));
        assertEquals(1750, verdict.removedChars());
        assertEquals(6750, verdict.totalChars());
    }

    @Test
    void ignoresTierBelowMinimumChars() {
        List<Glyph> all = new ArrayList<>(watermark(80));
        all.addAll(body(5000));

        assertFalse(WatermarkFilter.detect(all).applied());
    }

    @Test
    void ignoresTierWithEnoughVariety() {
        List<Glyph> all = new ArrayList<>(watermark(600));
        // 3600 个字符里 1200 个不同字符，去重比率 0.33，是正常文本不是水印。
        for (int i = 0; i < 1200; i++) {
            all.add(glyph((char) ('\u4e00' + i), WATERMARK_SIZE));
        }

        assertFalse(WatermarkFilter.detect(all).applied());
    }

    @Test
    void givesUpWhenRepeatedTierDominatesTheDocument() {
        List<Glyph> all = new ArrayList<>(watermark(5000));
        all.addAll(body(500));

        assertFalse(WatermarkFilter.detect(all).applied());
    }

    @Test
    void emptyInputDetectsNothing() {
        assertFalse(WatermarkFilter.detect(List.of()).applied());
        assertFalse(WatermarkFilter.detect(null).applied());
    }

    @Test
    void halfPointSizesShareOneBucket() {
        assertEquals(WatermarkFilter.bucketOf(30.0f), WatermarkFilter.bucketOf(30.2f));
        assertEquals(WatermarkFilter.bucketOf(29.9f), WatermarkFilter.bucketOf(30.0f));
    }

    @Test
    void stripDropsOnlyWatermarkAndKeepsGraphics() {
        List<Glyph> glyphs = new ArrayList<>(watermark(1750));
        glyphs.addAll(body(5000));
        PageData source = page(glyphs);
        WatermarkFilter.Verdict verdict = WatermarkFilter.detect(glyphs);
        assertTrue(verdict.applied());

        PageData clean = WatermarkFilter.strip(source, verdict);

        assertEquals(5000, clean.glyphs().size());
        assertEquals(source.width(), clean.width());
        assertEquals(source.height(), clean.height());
        assertSame(source.graphics(), clean.graphics());
        assertTrue(clean.glyphs().stream().allMatch(g -> g.size == BODY_SIZE));
    }

    @Test
    void stripKeepsPageWhenEverythingWouldGo() {
        PageData source = page(watermark(1750));
        // 整页都是水印字号时 detect 会因占比保护返回 NONE，这里直接构造一个「只看 55pt」的判定，
        // 验证 strip 自己也不会把页面清空。
        WatermarkFilter.Verdict only = new WatermarkFilter.Verdict(
                List.of(WATERMARK_SIZE), Set.of(WatermarkFilter.bucketOf(WATERMARK_SIZE)), 1750, 1750);

        assertSame(source, WatermarkFilter.strip(source, only));
    }

    @Test
    void stripIsNoOpWithoutVerdict() {
        PageData source = page(body(10));
        assertSame(source, WatermarkFilter.strip(source, WatermarkFilter.Verdict.NONE));
        assertSame(source, WatermarkFilter.strip(source, null));
    }
}
