package com.daliwan.tool.core.doc;

import com.daliwan.tool.core.ImageOrientation;
import com.daliwan.tool.util.FileNames;
import com.daliwan.tool.util.PngEncoder;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * 图片压缩：把照片、截图重编码成更小的文件。
 *
 * <p>按图的内容分成两条路：
 * <ul>
 *   <li><b>文档类</b>（白底为主：扫描件、网页/PDF 长截图）→ 量化成少量颜色的
 *       <b>索引色 PNG</b>。文字不带 JPEG 振铃，反而比原图更锐利，体积还能降一半以上。
 *       彩色很少（纯文字）时直接压成 1 位黑白 PNG，体积能降一个数量级。</li>
 *   <li><b>照片类</b> → JPEG，质量由压缩级别决定。</li>
 * </ul>
 *
 * <p>压缩级别（{@link Level}）控制「保真还是更小」的取舍，默认 {@link Level#NORMAL}。
 *
 * <p>不碰 EXIF 方向：重编码会丢掉整段 EXIF，所以先把方向烘进像素，避免手机照片横躺。
 *
 * <p>压完如果反而更大（小图、已高度压缩的 JPEG 很常见），就不写这个文件、当作「已够小」，
 * 免得给用户凭空多出一个更大的垃圾文件。
 */
public final class ImageCompressConverter {

    /** 右键菜单与命令行用的开关。 */
    public static final String FLAG = "--compress-image";

    /** 可选的档位开关：{@code --compress-level small} 或 {@code --compress-level=small}。 */
    public static final String LEVEL_FLAG = "--compress-level";

    /** 压缩级别：越往后越小、画质越让步。 */
    public enum Level {
        /** 高质量：索引色只减到 256 色 / JPEG 0.92，肉眼几乎看不出差别。 */
        HIGH("高质量", 256, 0.92f, 4096),
        /** 标准：文档 64 色、照片 JPEG 0.82，体积约为原来的三分之一。 */
        NORMAL("标准", 64, 0.82f, 4096),
        /** 小体积：文档 16 色、照片 JPEG 0.62 且长边压到 2560，能明显看到损失。 */
        SMALL("小体积", 32, 0.62f, 2560);

        private final String label;
        private final int documentColors;
        private final float jpegQuality;
        private final int maxSide;

        Level(String label, int documentColors, float jpegQuality, int maxSide) {
            this.label = label;
            this.documentColors = documentColors;
            this.jpegQuality = jpegQuality;
            this.maxSide = maxSide;
        }

        /** 中文名，设置页展示用。 */
        public String label() {
            return label;
        }

        /** 文档类图量化后的颜色数。 */
        public int documentColors() {
            return documentColors;
        }

        /** 照片类 JPEG 质量。 */
        public float jpegQuality() {
            return jpegQuality;
        }

        /** 照片类最长边上限（长条图不缩）。 */
        public int maxSide() {
            return maxSide;
        }

        /** 按名字解析（大小写不敏感），认不出时回落到 {@link #NORMAL}。 */
        public static Level parse(String value) {
            if (value == null) {
                return NORMAL;
            }
            for (Level level : values()) {
                if (level.name().equalsIgnoreCase(value.trim())) {
                    return level;
                }
            }
            return NORMAL;
        }
    }


    /** 支持的图片格式（不含动图 GIF——压缩只取首帧会丢帧，另当别论）。 */
    private static final Set<String> SUPPORTED = Set.of(
            ".png", ".jpg", ".jpeg", ".bmp", ".tif", ".tiff");

    private ImageCompressConverter() {
    }

    /** 支持的扩展名清单（带点、已排序），供右键菜单注册复用。 */
    public static List<String> extensions() {
        return SUPPORTED.stream().sorted().toList();
    }

    /** 判断扩展名是否受支持。 */
    public static boolean isSupported(Path file) {
        if (file == null || file.getFileName() == null) {
            return false;
        }
        String name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot > 0 && SUPPORTED.contains(name.substring(dot));
    }

    /** 支持的格式提示文案。 */
    public static String supportedExtensions() {
        return String.join(" / ", extensions());
    }

    /**
     * 压缩结果。
     *
     * @param output        生成的图片路径；压不动时为 {@code null}（没有生成任何文件）
     * @param originalBytes 源文件大小
     * @param compressedBytes 压缩后大小（压不动时即编码出来的大小，仅作参考）
     */
    public record Result(Path output, long originalBytes, long compressedBytes) {

        /** 是否真的产出了更小的文件。 */
        public boolean compressed() {
            return output != null;
        }

        /** 省下的百分比，正数表示变小。 */
        public int savedPercent() {
            if (output == null || originalBytes <= 0) {
                return 0;
            }
            return (int) Math.round((1 - compressedBytes / (double) originalBytes) * 100);
        }
    }

    /**
     * 压缩一张图片，输出到源文件同目录，命名 {@code 原名-压缩.jpg} / {@code 原名-压缩.png}。
     *
     * @param source 源图片
     * @return 压缩结果；压不动时 {@link Result#output()} 为 {@code null}
     * @throws ConversionException 文件不存在、格式不支持或读取/写出失败
     */
    public static Result convert(Path source) throws ConversionException {
        return convert(source, Level.NORMAL);
    }

    /**
     * 按指定级别压缩一张图片。
     *
     * @param source 源图片
     * @param level  压缩级别，{@code null} 视为 {@link Level#NORMAL}
     * @return 压缩结果；压不动时 {@link Result#output()} 为 {@code null}
     * @throws ConversionException 文件不存在、格式不支持或读取/写出失败
     */
    public static Result convert(Path source, Level level) throws ConversionException {
        if (source == null || !Files.isRegularFile(source)) {
            throw new ConversionException("文件不存在或已被移动");
        }
        if (!isSupported(source)) {
            throw new ConversionException("不支持的图片格式，仅支持 " + supportedExtensions());
        }
        Level strength = level == null ? Level.NORMAL : level;
        long originalBytes;
        BufferedImage image;
        try {
            originalBytes = Files.size(source);
            image = ImageIO.read(source.toFile());
        } catch (IOException e) {
            throw new ConversionException("读取图片失败：" + reason(e), e);
        }
        if (image == null) {
            throw new ConversionException("无法读取这张图片（格式不支持或文件损坏）");
        }

        // 重编码会丢掉 EXIF，先把方向烘进像素，避免手机照片横躺
        int orientation = ImageOrientation.read(source);
        if (orientation > 1) {
            image = ImageOrientation.apply(image, orientation);
        }
        image = limitSide(image, strength.maxSide());

        Analysis analysis = analyze(image);
        // 白底为主的图（扫描件 / 网页截图 / PDF 长图）走索引色，彩色多少只决定色数
        boolean documentLike = !analysis.transparent() && analysis.whiteRatio() > 0.5;
        // 纯文字、几乎没彩色：直接 1 位黑白，体积最小且文字最锐利
        boolean pureText = documentLike && analysis.colorRatio() < 0.005
                && strength != Level.HIGH;
        // JPEG 宽高上限 65535，超了就退回 PNG（长图可能很高）
        boolean tooLargeForJpeg = image.getWidth() > 65535 || image.getHeight() > 65535;
        boolean usePng = analysis.transparent() || documentLike || tooLargeForJpeg;
        String extension = usePng ? ".png" : ".jpg";
        Path parent = source.toAbsolutePath().getParent();
        String base = FileNames.baseName(source.getFileName().toString());
        Path target = FileNames.uniqueTarget(parent, base + "-压缩" + extension);

        try {
            if (analysis.transparent()) {
                writePng(image, target);
            } else if (pureText) {
                writeBinaryPng(binarize(image), target);
            } else if (documentLike) {
                writeIndexedPng(image, strength.documentColors(), target);
            } else if (tooLargeForJpeg) {
                writePng(image, target);
            } else {
                writeJpeg(image, target, strength.jpegQuality());
            }
            long compressedBytes = Files.size(target);
            if (compressedBytes >= originalBytes) {
                // 压不动就别留个更大的文件
                Files.deleteIfExists(target);
                return new Result(null, originalBytes, compressedBytes);
            }
            return new Result(target, originalBytes, compressedBytes);
        } catch (IOException e) {
            throw new ConversionException("写出压缩图片失败：" + reason(e), e);
        }
    }

    /**
     * 最长边超过上限时缩小；但极端长条图（长图 / 全景 / 长截图）<b>不缩</b>。
     *
     * <p>长图按「最长边 4096」缩会把短边一起压成几十像素（992×23851 → 170×4096），
     * 直接糊成一条什么也看不清。这类图只做质量压缩、保持尺寸。
     */
    private static BufferedImage limitSide(BufferedImage source, int maxSide) {
        int width = source.getWidth();
        int height = source.getHeight();
        int longer = Math.max(width, height);
        int shorter = Math.min(width, height);
        if (longer <= maxSide) {
            return source;
        }
        // 纵横比超过 3:1 视为长条，缩了只会毁掉内容，保持原尺寸
        if (shorter * 3L < longer) {
            return source;
        }
        double factor = maxSide / (double) longer;
        int targetWidth = Math.max(1, (int) Math.round(width * factor));
        int targetHeight = Math.max(1, (int) Math.round(height * factor));
        int type = source.getType() == BufferedImage.TYPE_CUSTOM
                ? BufferedImage.TYPE_INT_ARGB : source.getType();
        BufferedImage out = new BufferedImage(targetWidth, targetHeight, type);
        Graphics2D graphics = out.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        graphics.dispose();
        return out;
    }

    /** 图像分析结果：是否带真透明、彩色像素比例、白色（背景）像素比例。 */
    private record Analysis(boolean transparent, double colorRatio, double whiteRatio) {
    }

    /**
     * 统计「是否透明 / 彩色比例 / 白底比例」，用来决定压缩策略。
     *
     * <p>大图按步长抽样（最多约 200 万点），比例判断足够；但透明度要整图扫一遍，
     * 避免小面积透明被漏掉后当不透明处理、透明区变成黑块。
     */
    private static Analysis analyze(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        boolean transparent = image.getColorModel().hasAlpha() && hasTransparentPixel(image);
        long total = (long) width * height;
        int step = Math.max(1, (int) Math.sqrt(total / 2_000_000.0));
        long samples = 0;
        long color = 0;
        long white = 0;
        for (int y = 0; y < height; y += step) {
            for (int x = 0; x < width; x += step) {
                int rgb = image.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                if (max - min > 24) {
                    color++;
                }
                if ((r * 299 + g * 587 + b * 114) / 1000 > 230) {
                    white++;
                }
                samples++;
            }
        }
        return new Analysis(transparent, color / (double) samples, white / (double) samples);
    }

    private static boolean hasTransparentPixel(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((image.getRGB(x, y) >>> 24) < 255) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Otsu 阈值二值化：白底黑字的文档 / 截图转成 1 位黑白，体积最小、文字锐利。 */
    private static BufferedImage binarize(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] histogram = new int[256];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                histogram[luminance(image.getRGB(x, y))]++;
            }
        }
        int threshold = otsuThreshold(histogram, width * height);
        BufferedImage binary = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                binary.setRGB(x, y, luminance(image.getRGB(x, y)) < threshold ? 0x000000 : 0xFFFFFF);
            }
        }
        return binary;
    }

    private static int otsuThreshold(int[] histogram, int total) {
        long sum = 0;
        for (int t = 0; t < 256; t++) {
            sum += (long) t * histogram[t];
        }
        int background = 0;
        long backgroundSum = 0;
        double bestVariance = -1;
        int best = 128;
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
                best = t;
            }
        }
        return best;
    }

    private static int luminance(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000;
    }

    /** 写 1 位黑白 PNG：走 JDK 内置 PNG 编码器（灰度 / 索引色 ImageIO 直接支持）。 */
    private static void writeBinaryPng(BufferedImage binary, Path target) throws IOException {
        if (!ImageIO.write(binary, "png", target.toFile())) {
            throw new IOException("当前运行环境没有 PNG 编码器");
        }
    }

    /**
     * 写索引色 PNG：先把整图量化成 {@code colors} 色调色板，再逐行映射下标、流式落盘。
     *
     * <p>逐行映射（而不是先算出一整张 {@code byte[]}）是为了长图：一张 992×59000 的
     * 长图有近 6000 万个像素，索引数组也要 60 MB，加上解码后的原图很容易顶到堆上限。
     */
    private static void writeIndexedPng(BufferedImage image, int colors, Path target) throws IOException {
        ImageQuantizer.Palette palette = ImageQuantizer.build(image, colors);
        int width = image.getWidth();
        int[] row = new int[width];
        PngEncoder.writeIndexed(target, width, image.getHeight(), palette.palette(), (y, out) -> {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int x = 0; x < width; x++) {
                out[x] = (byte) palette.indexOf(row[x]);
            }
        });
    }

    /** 写 JPEG：先铺白底再画，透明区域不会变黑块；质量由压缩级别给出。 */
    private static void writeJpeg(BufferedImage image, Path target, float quality) throws IOException {
        BufferedImage canvas = new BufferedImage(
                image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = canvas.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }

        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IOException("当前运行环境没有 JPEG 编码器");
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(target.toFile())) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.setOutput(output);
            writer.write(null, new IIOImage(canvas, null, null), param);
        } finally {
            writer.dispose();
        }
    }

    /** 写 PNG：走自带 PngEncoder，ARGB 直出，不依赖 ImageIO 的写出插件。 */
    private static void writePng(BufferedImage image, Path target) throws IOException {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        PngEncoder.write(target, pixels, width, height);
    }

    private static String reason(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }
}
