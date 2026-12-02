package com.daliwan.tool.core.doc;

import java.awt.image.BufferedImage;

/**
 * 把真彩图量化成「少量颜色的索引图」，供索引色 PNG 编码使用。
 *
 * <p>为什么文档类图片值得专门量化：扫描件、渲染出来的长截图内容是黑字白底加少量彩色
 * 印章，真彩色存成 PNG 时每个像素要 4 字节、且有大量近似但不相等的抗锯齿灰，deflate
 * 压不动。量化到几十种颜色后，大片区域变成完全相同的字节，体积能降到三分之一以下，
 * 而且文字边缘反而更锐利（没有 JPEG 振铃）。
 *
 * <p>算法是经典的<b>中位切分</b>：先统计 5-5-5 直方图（32768 个桶），再把像素按
 * 最大跨度通道反复对半切，直到得到目标数量的盒子，每个盒子的平均色即一个调色板项。
 * 比「取最多的 N 种颜色」稳：照片里的渐变不会被切成突兀的几块。
 *
 * <p><b>黑与白受特殊保护</b>：接近纯白 / 纯黑的像素在统计阶段就被归到固定桶，
 * 写图时直接映射到调色板里的白、黑两项，不参与最近色查找。否则白底会被量化成
 * 浅灰、黑字被量化成深灰，整张图看着发灰。
 */
public final class ImageQuantizer {

    /** 每通道取样位数：5 位即 32 级，桶总数 32768，够细且内存可控。 */
    private static final int BITS = 5;
    private static final int LEVELS = 1 << BITS;
    private static final int BUCKETS = LEVELS * LEVELS * LEVELS;
    /** 白 / 黑判据：白要三通道都够亮，黑看亮度。 */
    private static final int WHITE_MIN = 236;
    private static final int BLACK_MAX_LUMA = 45;
    /** 灰色档位数：黑白 + 中间 6 级。中性像素直接落档，不做最近色搜索。 */
    private static final int GREY_STEPS = 8;
    /** 判定「中性色」的饱和度上限（max-min），超过就按彩色处理。 */
    private static final int NEUTRAL_SAT = 22;
    /** 彩色像素在直方图里的权重倍数（见 {@code build} 里的说明）。 */
    private static final int COLOR_WEIGHT = 6;
    /** 盒子可以继续切分的最小像素数，防止为了凑数切出只有一个像素的盒子。 */
    private static final long MIN_BOX_PIXELS = 16;

    private ImageQuantizer() {
    }

    /**
     * 量化结果。
     *
     * @param palette    调色板，每项 {@code 0xRRGGBB}；前 {@value #GREY_STEPS} 项是固定灰阶
     * @param lookup     32768 个桶各自对应的调色板下标
     * @param whiteIndex 白色对应的下标
     * @param blackIndex 黑色对应的下标
     * @param greyBase   固定灰阶在调色板里的起始下标
     */
    public record Palette(int[] palette, int[] lookup, int whiteIndex, int blackIndex, int greyBase) {

        /** 取一个像素的调色板下标：白、黑、中性灰直接落档，其余查直方图查找表。 */
        public int indexOf(int argb) {
            int r = (argb >> 16) & 0xFF;
            int g = (argb >> 8) & 0xFF;
            int b = argb & 0xFF;
            if (isWhite(r, g, b)) {
                return whiteIndex;
            }
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            // 中性色（黑字抗锯齿、灰底）统一落到固定灰阶：这一条把文字边缘的「近似白」
            // 收敛成少数几个下标，索引图的行内重复度高，体积能明显再降
            if (max - min <= NEUTRAL_SAT) {
                int luma = luma(r, g, b);
                if (luma <= BLACK_MAX_LUMA) {
                    return blackIndex;
                }
                return greyBase + greySlot(luma);
            }
            return lookup[bucket(r, g, b)];
        }
    }

    /** 统计直方图并切分调色板；{@code maxColors} 会被夹到 2~256。 */
    public static Palette build(BufferedImage image, int maxColors) {
        int colors = Math.max(2, Math.min(256, maxColors));
        int width = image.getWidth();
        int height = image.getHeight();
        long[] counts = new long[BUCKETS];
        long[] sumR = new long[BUCKETS];
        long[] sumG = new long[BUCKETS];
        long[] sumB = new long[BUCKETS];

        int[] row = new int[width];
        long colored = 0;
        long total = 0;
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int x = 0; x < width; x++) {
                int argb = row[x];
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                // 白 / 黑先归到固定桶，切分时它们会被单独成盒
                int key;
                if (isWhite(r, g, b)) {
                    r = 255;
                    g = 255;
                    b = 255;
                    key = BUCKETS - 1;
                } else if (luma(r, g, b) <= BLACK_MAX_LUMA) {
                    r = 0;
                    g = 0;
                    b = 0;
                    key = 0;
                } else {
                    key = bucket(r, g, b);
                }
                // 彩色像素加权：印章、彩色 logo、实物照片往往只占很小面积，按像素数切分
                // 会被大片白底挤掉颜色（蓝 logo 直接变黑）。加权后它们能分到调色板名额。
                boolean saturated = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) >= 40;
                int weight = saturated ? COLOR_WEIGHT : 1;
                if (saturated) {
                    colored += COLOR_WEIGHT;
                }
                total += weight;
                counts[key] += weight;
                sumR[key] += (long) r * weight;
                sumG[key] += (long) g * weight;
                sumB[key] += (long) b * weight;
            }
        }

        // 黑白两桶不参与切分：它们已经由固定灰阶覆盖，再占用彩色名额纯属浪费
        long[] body = counts.clone();
        body[0] = 0;
        body[BUCKETS - 1] = 0;
        // 彩色够多时，中性灰也退出切分（它们有固定灰阶兜底），把名额全让给真正的颜色；
        // 彩色太少（近灰度图）时反而要留着中性色，否则灰阶被压成 8 级会分层
        if (total > 0 && colored / (double) total >= 0.02) {
            for (int index = 0; index < BUCKETS; index++) {
                if (isNeutralBucket(index)) {
                    body[index] = 0;
                }
            }
        }
        Box[] boxes = split(body, Math.max(2, colors - GREY_STEPS));
        int[] palette = new int[GREY_STEPS + boxes.length];
        for (int i = 0; i < GREY_STEPS; i++) {
            int value = Math.round(i * 255f / (GREY_STEPS - 1));
            palette[i] = (value << 16) | (value << 8) | value;
        }
        for (int i = 0; i < boxes.length; i++) {
            Box box = boxes[i];
            long count = box.pixels;
            if (count == 0) {
                palette[GREY_STEPS + i] = 0x808080;
                continue;
            }
            int r = (int) Math.round(box.sumR / (double) count);
            int g = (int) Math.round(box.sumG / (double) count);
            int b = (int) Math.round(box.sumB / (double) count);
            palette[GREY_STEPS + i] = (r << 16) | (g << 8) | b;
        }
        int[] lookup = buildLookup(palette);
        return new Palette(palette, lookup, GREY_STEPS - 1, 0, 0);
    }

    /** 亮度落到的灰阶档位（0 黑 ~ {@code GREY_STEPS-1} 白）。 */
    private static int greySlot(int luma) {
        int slot = Math.round(luma * (GREY_STEPS - 1) / 255f);
        return Math.max(0, Math.min(GREY_STEPS - 1, slot));
    }

    /**
     * 在直方图上做中位切分。
     *
     * <p>每一轮挑「像素数最多、且某个通道跨度还没到 1」的盒子，沿其跨度最大的通道找到
     * 像素数中位点切开。这样像素多的区域（白底、黑字）优先细分，冷门颜色被合并，
     * 与视觉感知基本一致。
     */
    private static Box[] split(long[] counts, int maxColors) {
        Box root = new Box(0, LEVELS - 1, 0, LEVELS - 1, 0, LEVELS - 1);
        for (int index = 0; index < BUCKETS; index++) {
            long count = counts[index];
            if (count == 0) {
                continue;
            }
            int r = (index >> (BITS * 2)) & (LEVELS - 1);
            int g = (index >> BITS) & (LEVELS - 1);
            int b = index & (LEVELS - 1);
            if (r < root.rMin) root.rMin = r;
            if (r > root.rMax) root.rMax = r;
            if (g < root.gMin) root.gMin = g;
            if (g > root.gMax) root.gMax = g;
            if (b < root.bMin) root.bMin = b;
            if (b > root.bMax) root.bMax = b;
        }
        java.util.List<Box> boxes = new java.util.ArrayList<>();
        java.util.Set<Box> frozen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        boxes.add(root);
        recount(root, counts);
        while (boxes.size() < maxColors) {
            Box target = null;
            for (Box box : boxes) {
                if (frozen.contains(box) || box.pixels < MIN_BOX_PIXELS) {
                    continue;
                }
                int span = Math.max(box.rMax - box.rMin, Math.max(box.gMax - box.gMin, box.bMax - box.bMin));
                if (span > 0 && (target == null || box.pixels > target.pixels)) {
                    target = box;
                }
            }
            if (target == null) {
                break;
            }
            Box[] halves = cut(target, counts);
            if (halves == null) {
                // 切不动（整块落在同一个桶里，或两半里有一半是空的）就冻结它，别再选它
                frozen.add(target);
                continue;
            }
            boxes.remove(target);
            boxes.add(halves[0]);
            boxes.add(halves[1]);
        }
        return boxes.toArray(new Box[0]);
    }

    /** 沿跨度最大的通道按像素中位数把盒子切成两半；切不开返回 {@code null}。 */
    private static Box[] cut(Box box, long[] counts) {
        int channel = box.widestChannel();
        if (channel < 0) {
            return null;
        }
        int min = channel == 0 ? box.rMin : channel == 1 ? box.gMin : box.bMin;
        int max = channel == 0 ? box.rMax : channel == 1 ? box.gMax : box.bMax;
        long half = box.pixels / 2;
        long running = 0;
        // 缺省切在倒数第二层：像素集中在最后一层（白底图很常见）时中位数永远达不到，
        // 但「最后一层单独成盒」仍然是有效切分，不能因此判定切不动
        int cutAt = max - 1;
        for (int v = min; v < max; v++) {
            running += countPlane(box, counts, channel, v);
            if (running >= half) {
                cutAt = v;
                break;
            }
        }
        if (cutAt < min || cutAt >= max) {
            return null;
        }
        Box first;
        Box second;
        if (channel == 0) {
            first = new Box(box.rMin, cutAt, box.gMin, box.gMax, box.bMin, box.bMax);
            second = new Box(cutAt + 1, box.rMax, box.gMin, box.gMax, box.bMin, box.bMax);
        } else if (channel == 1) {
            first = new Box(box.rMin, box.rMax, box.gMin, cutAt, box.bMin, box.bMax);
            second = new Box(box.rMin, box.rMax, cutAt + 1, box.gMax, box.bMin, box.bMax);
        } else {
            first = new Box(box.rMin, box.rMax, box.gMin, box.gMax, box.bMin, cutAt);
            second = new Box(box.rMin, box.rMax, box.gMin, box.gMax, cutAt + 1, box.bMax);
        }
        recount(first, counts);
        recount(second, counts);
        if (first.pixels == 0 || second.pixels == 0) {
            return null;
        }
        return new Box[]{first, second};
    }

    /** 统计盒子某一层（通道固定为 {@code value}）的像素数。 */
    private static long countPlane(Box box, long[] counts, int channel, int value) {
        long total = 0;
        if (channel == 0) {
            for (int g = box.gMin; g <= box.gMax; g++) {
                for (int b = box.bMin; b <= box.bMax; b++) {
                    total += counts[bucketOf(value, g, b)];
                }
            }
        } else if (channel == 1) {
            for (int r = box.rMin; r <= box.rMax; r++) {
                for (int b = box.bMin; b <= box.bMax; b++) {
                    total += counts[bucketOf(r, value, b)];
                }
            }
        } else {
            for (int r = box.rMin; r <= box.rMax; r++) {
                for (int g = box.gMin; g <= box.gMax; g++) {
                    total += counts[bucketOf(r, g, value)];
                }
            }
        }
        return total;
    }

    /** 重新累计盒子的像素数与各通道和。 */
    private static void recount(Box box, long[] counts) {
        long pixels = 0;
        long sr = 0;
        long sg = 0;
        long sb = 0;
        for (int r = box.rMin; r <= box.rMax; r++) {
            for (int g = box.gMin; g <= box.gMax; g++) {
                for (int b = box.bMin; b <= box.bMax; b++) {
                    long count = counts[bucketOf(r, g, b)];
                    if (count == 0) {
                        continue;
                    }
                    pixels += count;
                    sr += count * (r * 255L / (LEVELS - 1));
                    sg += count * (g * 255L / (LEVELS - 1));
                    sb += count * (b * 255L / (LEVELS - 1));
                }
            }
        }
        box.pixels = pixels;
        box.sumR = sr;
        box.sumG = sg;
        box.sumB = sb;
    }

    /** 每个桶找最近的调色板项，查一次表即可，避免逐像素做 256 次比较。 */
    private static int[] buildLookup(int[] palette) {
        int[] lookup = new int[BUCKETS];
        for (int index = 0; index < BUCKETS; index++) {
            int r = ((index >> (BITS * 2)) & (LEVELS - 1)) * 255 / (LEVELS - 1);
            int g = ((index >> BITS) & (LEVELS - 1)) * 255 / (LEVELS - 1);
            int b = (index & (LEVELS - 1)) * 255 / (LEVELS - 1);
            lookup[index] = nearest(palette, (r << 16) | (g << 8) | b);
        }
        return lookup;
    }

    private static int nearest(int[] palette, int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int best = 0;
        long bestDistance = Long.MAX_VALUE;
        for (int i = 0; i < palette.length; i++) {
            int pr = (palette[i] >> 16) & 0xFF;
            int pg = (palette[i] >> 8) & 0xFF;
            int pb = palette[i] & 0xFF;
            // 加权平方距离（人眼对绿更敏感）
            long dr = r - pr;
            long dg = g - pg;
            long db = b - pb;
            long distance = 2 * dr * dr + 4 * dg * dg + 3 * db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    private static int bucket(int r, int g, int b) {
        return bucketOf(r * (LEVELS - 1) / 255, g * (LEVELS - 1) / 255, b * (LEVELS - 1) / 255);
    }

    private static int bucketOf(int r, int g, int b) {
        return (r << (BITS * 2)) | (g << BITS) | b;
    }

    private static boolean isWhite(int r, int g, int b) {
        return r >= WHITE_MIN && g >= WHITE_MIN && b >= WHITE_MIN;
    }

    /** 这个桶是不是中性色（RGB 三通道基本相同，会被固定灰阶接管）。 */
    private static boolean isNeutralBucket(int index) {
        int r = ((index >> (BITS * 2)) & (LEVELS - 1)) * 255 / (LEVELS - 1);
        int g = ((index >> BITS) & (LEVELS - 1)) * 255 / (LEVELS - 1);
        int b = (index & (LEVELS - 1)) * 255 / (LEVELS - 1);
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return max - min <= NEUTRAL_SAT;
    }

    private static int luma(int r, int g, int b) {
        return (r * 299 + g * 587 + b * 114) / 1000;
    }

    /** 三维盒子（桶坐标）。 */
    private static final class Box {
        int rMin;
        int rMax;
        int gMin;
        int gMax;
        int bMin;
        int bMax;
        long pixels;
        long sumR;
        long sumG;
        long sumB;

        Box(int rMin, int rMax, int gMin, int gMax, int bMin, int bMax) {
            this.rMin = rMin;
            this.rMax = rMax;
            this.gMin = gMin;
            this.gMax = gMax;
            this.bMin = bMin;
            this.bMax = bMax;
        }

        /** 返回跨度最大的通道（0=R 1=G 2=B）；没有可切通道时返回 -1。 */
        int widestChannel() {
            int rSpan = rMax - rMin;
            int gSpan = gMax - gMin;
            int bSpan = bMax - bMin;
            int best = -1;
            int span = 0;
            if (rSpan > span) {
                span = rSpan;
                best = 0;
            }
            if (gSpan > span) {
                span = gSpan;
                best = 1;
            }
            if (bSpan > span) {
                best = 2;
            }
            return best;
        }
    }
}
