package com.daliwan.tool.core.doc;

import stirling.software.officeconvert.extract.Glyph;
import stirling.software.officeconvert.extract.PageData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 剔除 PDF 里的「重复字水印」。
 *
 * <p>报价单、合同、图纸这类 PDF 常把「京东报价单」「内部资料 严禁外传」做成
 * 背景大字铺满整页。它们和正文一样是有文本层的字，所以按坐标聚类的表格识别
 * 会把它们当成内容，在每一个行列位置都塞进一个单字，把本来整齐的表数据
 * 纵向撑碎成好几行 —— 转出来的 xlsx 满屏是「价 / 报 / 件 / 器」这种孤立字。
 *
 * <p>识别不靠绝对字号（同一份文档里正文字号千差万别，跨文档更不可比），
 * 而是靠「同字号档内的字符重复度」：水印是少数几个字反复出现，
 * 例如 1749 个字符只由 7 个不同的字构成（比率 0.004）；而真正的正文
 * 哪怕全是数字，去重比率也在 0.08 以上。判据见 {@link #MAX_DISTINCT_RATIO}。
 *
 * <p>三重保护，宁可漏杀不可错杀：
 * <ol>
 *   <li>该字号档至少 {@link #MIN_CHARS} 个字符，避免把标题、页码当成水印；</li>
 *   <li>被判为水印的字符总数不超过全文 {@link #MAX_SHARE}，否则认为是文档本身
 *       内容高度重复（如全是「0」的表格），整体放弃剔除；</li>
 *   <li>单页剔完一个字都不剩时保留原页，绝不清空。</li>
 * </ol>
 */
public final class WatermarkFilter {

    /** 判为水印所需的最少字符数。 */
    static final int MIN_CHARS = 100;

    /** 去重比率上界：去重字符数 / 总字符数。水印是少数几个字反复出现。 */
    static final double MAX_DISTINCT_RATIO = 0.02;

    /** 水印字符占全文的比例上界，超过则不认为这是水印。 */
    static final double MAX_SHARE = 0.6;

    /** 一份文档里最多同时认几档水印字号，防止误判扩散。 */
    private static final int MAX_TIERS = 4;

    /**
     * 判定结果。
     *
     * @param sizes        水印字号（降序，供界面显示）
     * @param buckets      内部用的半磅档位
     * @param totalChars   全文参与统计的字符数
     * @param removedChars 预计被剔除的字符数
     */
    public record Verdict(List<Float> sizes, Set<Integer> buckets, int totalChars, int removedChars) {

        /** 什么都没判出来。 */
        public static final Verdict NONE = new Verdict(List.of(), Set.of(), 0, 0);

        public Verdict {
            sizes = List.copyOf(sizes);
            buckets = Set.copyOf(buckets);
        }

        /** 是否真的抓到了水印。 */
        public boolean applied() {
            return !buckets.isEmpty();
        }

        /** 这个字号的字是否属于水印。 */
        public boolean covers(float size) {
            return buckets.contains(bucketOf(size));
        }
    }

    private WatermarkFilter() {
    }

    /** 字号按半磅归档，避免 29.98 与 30.02 被算成两档。 */
    static int bucketOf(float size) {
        return Math.round(size * 2f);
    }

    /**
     * 从全文字形里找出水印字号。
     *
     * @param glyphs 全文所有页的 {@code PageData.glyphs()} 拼起来
     */
    public static Verdict detect(List<Glyph> glyphs) {
        if (glyphs == null || glyphs.isEmpty()) {
            return Verdict.NONE;
        }
        Counter counter = new Counter();
        for (Glyph glyph : glyphs) {
            counter.add(glyph);
        }
        return counter.verdict();
    }

    /**
     * 边读边统计的累计器。
     *
     * <p>不保留字形本身：几百页的文档全量留着会有上百万个对象，这里只累加
     * 「每档多少字、每档出现过哪些字符」，内存与页数无关。
     */
    public static final class Counter {

        private final Map<Integer, Integer> totals = new HashMap<>();
        private final Map<Integer, Set<Integer>> distinct = new HashMap<>();
        private int grand;

        public void add(Glyph glyph) {
            if (glyph == null || glyph.text == null || glyph.isSpace()) {
                return;
            }
            String text = glyph.text;
            int count = text.codePointCount(0, text.length());
            if (count == 0) {
                return;
            }
            int bucket = bucketOf(glyph.size);
            totals.merge(bucket, count, Integer::sum);
            grand += count;
            Set<Integer> bag = distinct.computeIfAbsent(bucket, key -> new HashSet<>());
            text.codePoints().forEach(bag::add);
        }

        /** 用目前累计到的数据给出判定。 */
        public Verdict verdict() {
            if (grand == 0) {
                return Verdict.NONE;
            }
            List<Integer> hits = new ArrayList<>();
            for (Map.Entry<Integer, Integer> entry : totals.entrySet()) {
                int total = entry.getValue();
                int unique = distinct.get(entry.getKey()).size();
                if (total >= MIN_CHARS && unique / (double) total < MAX_DISTINCT_RATIO) {
                    hits.add(entry.getKey());
                }
            }
            if (hits.isEmpty()) {
                return new Verdict(List.of(), Set.of(), grand, 0);
            }
            hits.sort(Comparator.comparingInt((Integer bucket) -> totals.get(bucket)).reversed());
            if (hits.size() > MAX_TIERS) {
                hits = new ArrayList<>(hits.subList(0, MAX_TIERS));
            }

            int removed = 0;
            for (int bucket : hits) {
                removed += totals.get(bucket);
            }
            // 保护 2：整篇文档都是这种重复内容，说明不是水印，别动。
            if (removed > grand * MAX_SHARE) {
                return new Verdict(List.of(), Set.of(), grand, 0);
            }

            List<Float> sizes = new ArrayList<>(hits.size());
            for (int bucket : hits) {
                sizes.add(bucket / 2f);
            }
            sizes.sort(Comparator.reverseOrder());
            return new Verdict(sizes, new HashSet<>(hits), grand, removed);
        }
    }

    /**
     * 按判定结果剥掉一页里的水印字形。
     *
     * <p>页面本身不动，只重建字形列表：图形、链接、表单控件原样带过去，
     * 表格线还在，所以列识别不受影响。
     */
    public static PageData strip(PageData page, Verdict verdict) {
        if (page == null || verdict == null || !verdict.applied()) {
            return page;
        }
        List<Glyph> glyphs = keep(page.glyphs(), verdict);
        if (glyphs.size() == page.glyphs().size()) {
            return page;
        }
        // 保护 3：这一页全是水印字号时保留原样，宁可难看也不清空。
        if (glyphs.isEmpty()) {
            return page;
        }
        return new PageData(page.index(), page.width(), page.height(), page.direction(),
                glyphs, keep(page.hidden(), verdict), keep(page.rotated(), verdict),
                page.graphics(), page.links(), page.widgets());
    }

    private static List<Glyph> keep(List<Glyph> glyphs, Verdict verdict) {
        List<Glyph> kept = new ArrayList<>(glyphs.size());
        for (Glyph glyph : glyphs) {
            if (glyph == null || !verdict.covers(glyph.size)) {
                kept.add(glyph);
            }
        }
        return kept;
    }
}
