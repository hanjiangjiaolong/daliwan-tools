package com.daliwan.tool.core;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 二维码生成与识别，基于 ZXing。
 *
 * <p>本类只处理位图数据，不引用 JavaFX，界面层负责把 {@link BitMatrix} 画成图片。
 */
public final class QrCodeService {

    /** 解码前允许的最长边：只缩小大图，<b>绝不放大</b>。放大插值会把二维码边缘糊掉。 */
    private static final int MAX_SIDE = 2000;

    /** 小于这个边长才尝试放大重试；大图放大既慢又无收益。 */
    private static final int SMALL_SIDE = 400;

    /** 容错级别：级别越高可恢复的破损面积越大，但相同内容需要更高的版本（更密的点阵）。 */
    public enum Level {
        LOW("L · 约 7%", ErrorCorrectionLevel.L),
        MEDIUM("M · 约 15%", ErrorCorrectionLevel.M),
        QUARTILE("Q · 约 25%", ErrorCorrectionLevel.Q),
        HIGH("H · 约 30%", ErrorCorrectionLevel.H);

        private final String label;
        private final ErrorCorrectionLevel zxingLevel;

        Level(String label, ErrorCorrectionLevel zxingLevel) {
            this.label = label;
            this.zxingLevel = zxingLevel;
        }

        public ErrorCorrectionLevel zxingLevel() {
            return zxingLevel;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private QrCodeService() {
    }

    /**
     * 生成二维码点阵。
     *
     * @param text   内容，按 UTF-8 编码
     * @param size   期望边长（像素）；实际边长可能略小，以返回矩阵为准
     * @param level  容错级别
     * @param margin 四周留白（模块数），0–4
     * @throws QrCodeException 内容为空或超出二维码容量
     */
    public static BitMatrix encode(String text, int size, Level level, int margin) throws QrCodeException {
        if (text == null || text.isEmpty()) {
            throw new QrCodeException("内容为空，无法生成二维码");
        }
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.ERROR_CORRECTION, level.zxingLevel());
        hints.put(EncodeHintType.MARGIN, Math.max(0, Math.min(4, margin)));
        try {
            return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
        } catch (WriterException e) {
            throw new QrCodeException("内容过长，超出二维码容量（约 2900 字节），请缩短后重试", e);
        }
    }

    /**
     * 识别图片中的二维码，支持常见位图格式与带透明通道的 PNG。
     *
     * <p>ZXing 默认的 {@link HybridBinarizer} 是局部自适应二值化，对「清晰原图」很好，
     * 但遇到两类常见图会失效：
     * <ul>
     *   <li>被软件放大过、边缘被插值糊掉的截图（局部阈值把模块连成一片）；</li>
     *   <li>浅色码深色底的反色二维码。</li>
     * </ul>
     * 这里按代价从低到高多试几轮：原图两种二值化器 → 硬二值化 / 小图放大 / 反色。
     * 绝大多数图第一轮就返回，只有真正难读的图才会走到后面的预处理。
     *
     * @param image 源图
     * @return 二维码内容
     * @throws QrCodeException 未识别到二维码
     */
    public static String decode(BufferedImage image) throws QrCodeException {
        if (image == null) {
            throw new QrCodeException("图片为空");
        }
        BufferedImage base = limitSide(flattenOnWhite(image));
        Map<DecodeHintType, Object> hints = decodeHints();

        // 快路径：原图 + 局部自适应二值化，正常图片一次命中。
        String text = tryDecode(base, true, hints);
        if (text != null) {
            return text;
        }
        // 全局直方图二值化：放大糊图、光照渐变图靠它救回（实测 1823×2000 的糊图一次成功）。
        text = tryDecode(base, false, hints);
        if (text != null) {
            return text;
        }

        // 到这里才做耗时的预处理，避免拖慢正常图片。
        for (BufferedImage candidate : extraCandidates(base)) {
            for (boolean hybrid : new boolean[]{true, false}) {
                text = tryDecode(candidate, hybrid, hints);
                if (text != null) {
                    return text;
                }
            }
        }
        throw new QrCodeException("未在图片中识别到二维码，请确认图片清晰、未被裁切或遮挡");
    }

    private static Map<DecodeHintType, Object> decodeHints() {
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        return hints;
    }

    /** 单次尝试；失败返回 null，不抛给调用方。 */
    private static String tryDecode(BufferedImage image, boolean hybrid,
            Map<DecodeHintType, Object> hints) {
        try {
            LuminanceSource source = new BufferedImageLuminanceSource(image);
            BinaryBitmap bitmap = new BinaryBitmap(
                    hybrid ? new HybridBinarizer(source) : new GlobalHistogramBinarizer(source));
            Result result = new MultiFormatReader().decode(bitmap, hints);
            return result.getText();
        } catch (ReaderException e) {
            return null;
        }
    }

    /** 难读图片的候选预处理，按有效性排序。 */
    private static List<BufferedImage> extraCandidates(BufferedImage base) {
        List<BufferedImage> list = new ArrayList<>(4);
        // 1. 全局阈值硬二值化，直接抹掉插值灰边（对糊图最有效）。
        list.add(binarize(base, otsu(base)));
        // 2. 很小的码用最近邻放大，让模块重新变成多个像素；绝不用插值放大。
        int side = Math.max(base.getWidth(), base.getHeight());
        if (side < SMALL_SIDE) {
            for (int factor = 2; factor <= 3 && side * factor <= MAX_SIDE; factor++) {
                list.add(scale(base, factor, false));
            }
        }
        // 3. 反色（浅色码深色底）。
        list.add(invert(base));
        return list;
    }

    /** 只缩小、不放大：把超大照片等比压到 {@link #MAX_SIDE} 以内。 */
    private static BufferedImage limitSide(BufferedImage src) {
        int width = src.getWidth();
        int height = src.getHeight();
        int side = Math.max(width, height);
        if (side <= MAX_SIDE) {
            return src;
        }
        double factor = MAX_SIDE / (double) side;
        int targetWidth = Math.max(1, (int) Math.round(width * factor));
        int targetHeight = Math.max(1, (int) Math.round(height * factor));
        BufferedImage out = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, targetWidth, targetHeight, null);
        g.dispose();
        return out;
    }

    private static BufferedImage scale(BufferedImage src, int factor, boolean smooth) {
        int width = src.getWidth() * factor;
        int height = src.getHeight() * factor;
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, smooth
                ? RenderingHints.VALUE_INTERPOLATION_BILINEAR
                : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(src, 0, 0, width, height, null);
        g.dispose();
        return out;
    }

    /** Otsu 类间方差最大化求全局阈值，比写死 128 更耐低对比度与偏色。 */
    private static int otsu(BufferedImage src) {
        int[] histogram = new int[256];
        int total = src.getWidth() * src.getHeight();
        long sum = 0;
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int lum = luminance(src.getRGB(x, y));
                histogram[lum]++;
                sum += (long) lum;
            }
        }
        int background = 0;
        long backgroundSum = 0;
        double bestVariance = -1;
        int bestThreshold = 128;
        for (int t = 0; t < 256; t++) {
            background += histogram[t];
            if (background == 0) {
                continue;
            }
            int foreground = total - background;
            if (foreground == 0) {
                break;
            }
            backgroundSum += (long) t * histogram[t];
            double meanBackground = backgroundSum / (double) background;
            double meanForeground = (sum - backgroundSum) / (double) foreground;
            double delta = meanBackground - meanForeground;
            double variance = background * (double) foreground * delta * delta;
            if (variance > bestVariance) {
                bestVariance = variance;
                bestThreshold = t;
            }
        }
        return bestThreshold;
    }

    private static BufferedImage binarize(BufferedImage src, int threshold) {
        int width = src.getWidth();
        int height = src.getHeight();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                out.setRGB(x, y, luminance(src.getRGB(x, y)) < threshold ? 0x000000 : 0xFFFFFF);
            }
        }
        return out;
    }

    private static BufferedImage invert(BufferedImage src) {
        int width = src.getWidth();
        int height = src.getHeight();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int value = 255 - luminance(src.getRGB(x, y));
                out.setRGB(x, y, (value << 16) | (value << 8) | value);
            }
        }
        return out;
    }

    private static int luminance(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000;
    }

    /** 透明背景会干扰二值化，先铺一层白底，同时统一成三通道。 */
    private static BufferedImage flattenOnWhite(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_RGB) {
            return source;
        }
        BufferedImage out = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, source.getWidth(), source.getHeight());
        g.drawImage(source, 0, 0, null);
        g.dispose();
        return out;
    }
}
