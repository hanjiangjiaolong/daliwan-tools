package com.daliwan.tool.core.doc;

import com.daliwan.tool.util.FileNames;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * PDF 压缩：把文档里的图片重新采样、重编码，文字与矢量内容原样保留。
 *
 * <p>PDF 的体积大头几乎总是内嵌图片：扫描件动辄一页一张 300 DPI 的位图，
 * 导出型的 PPT / Word 也常把截图按原分辨率塞进去。这里逐页找出图片对象
 * （含嵌套在表单 XObject 里的），超过分辨率上限的先缩到上限、再按档位重编码成 JPEG，
 * 页面上的文字、矢量线条、可选中可搜索的特性都不动。
 *
 * <p>处理的是图片对象本身，所以页面的摆放位置、尺寸、页数都不变——只是同一块区域
 * 用更少的像素画出来。
 *
 * <p>带透明遮罩（{@code /SMask}、{@code /Mask}）的图不碰：缩放之后遮罩的像素尺寸对不上，
 * 硬替换会出现黑块或白边，宁可不压。解码失败（少见的色彩空间 / 编码器缺失）也只跳过那一张。
 *
 * <p>压完不比原文件小就删掉输出、当作「没得压」——纯文字 PDF、已经很紧凑的文档很常见，
 * 不该凭空多出一个更大的文件。
 */
public final class PdfCompressConverter {

    /** 右键菜单与命令行用的开关。 */
    public static final String FLAG = "--compress-pdf";

    /** 可选档位开关：{@code --pdf-level small} 或 {@code --pdf-level=small}。 */
    public static final String LEVEL_FLAG = "--pdf-level";

    /** 嵌套表单 XObject 的递归深度上限：正常 PDF 一两层就到底了，防畸形文件死循环。 */
    private static final int MAX_DEPTH = 3;

    /** 小于这个边长的图基本是图标、水印，重编码只会糊掉，直接跳过。 */
    private static final int MIN_SIDE = 48;

    /**
     * 压缩档位：控制图片最长边与 JPEG 质量。
     *
     * <p>与图片压缩共用设置页里的「压缩强度」三档，名字保持一致，
     * 用户不用为两类文件分别记两套档位。
     */
    public enum Level {
        /** 高质量：长边最多 2400，JPEG 0.86，打印也够看。 */
        HIGH("高质量", 2400, 0.86f, 256 * 1024),
        /** 标准：长边最多 1600（约 A4 135 DPI），JPEG 0.75，屏幕阅读清晰。 */
        NORMAL("标准", 1600, 0.75f, 160 * 1024),
        /** 小体积：长边最多 1200，JPEG 0.62，字会发虚但还能读。 */
        SMALL("小体积", 1200, 0.62f, 96 * 1024);

        private final String label;
        private final int maxSide;
        private final float quality;
        private final long minBytes;

        Level(String label, int maxSide, float quality, long minBytes) {
            this.label = label;
            this.maxSide = maxSide;
            this.quality = quality;
            this.minBytes = minBytes;
        }

        /** 中文名，设置页与结果提示用。 */
        public String label() {
            return label;
        }

        /** 图片最长边上限（像素）。 */
        public int maxSide() {
            return maxSide;
        }

        /** JPEG 重编码质量。 */
        public float quality() {
            return quality;
        }

        /**
         * 不缩尺寸时的重编码门槛：原图小于这个字节数就不值得再压一遍。
         *
         * <p>尺寸超限的图不受这条限制——再小也要缩，缩了才省得下来。
         */
        public long minBytes() {
            return minBytes;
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

    /**
     * 压缩结果。
     *
     * @param output          生成的 PDF；没压动时为 {@code null}（没有生成任何文件）
     * @param originalBytes   源文件大小
     * @param compressedBytes 压缩后大小（没压动时是试算出来的大小，仅作参考）
     * @param images          实际重编码的图片张数
     */
    public record Result(Path output, long originalBytes, long compressedBytes, int images) {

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

    private PdfCompressConverter() {
    }

    /** 按标准档压缩一份 PDF。 */
    public static Result compress(Path source) throws ConversionException {
        return compress(source, Level.NORMAL);
    }

    /**
     * 按指定档位压缩一份 PDF，输出到源文件同目录，命名 {@code 原名-压缩.pdf}。
     *
     * @param source 源 PDF
     * @param level  压缩档位，{@code null} 视为 {@link Level#NORMAL}
     * @return 压缩结果；没压动时 {@link Result#output()} 为 {@code null}
     * @throws ConversionException 文件不存在、不是 PDF、加密打不开或读写失败
     */
    public static Result compress(Path source, Level level) throws ConversionException {
        if (source == null || !Files.isRegularFile(source)) {
            throw new ConversionException("文件不存在或已被移动");
        }
        if (!isPdf(source)) {
            throw new ConversionException("不是 PDF 文件");
        }
        Level strength = level == null ? Level.NORMAL : level;
        Path absolute = source.toAbsolutePath();
        Path parent = absolute.getParent();
        String base = FileNames.baseName(absolute.getFileName().toString());

        long originalBytes;
        try {
            originalBytes = Files.size(absolute);
        } catch (IOException e) {
            throw new ConversionException("读取文件大小失败：" + reason(e), e);
        }

        try (PDDocument document = Loader.loadPDF(absolute.toFile())) {
            if (document.getNumberOfPages() == 0) {
                throw new ConversionException("这份 PDF 里没有页面");
            }
            Stats stats = new Stats();
            // 同一个图片对象可能被多页共用，按对象身份去重，免得反复解码同一个流
            Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (PDPage page : document.getPages()) {
                recompress(document, page.getResources(), strength, seen, stats, 0);
            }
            if (stats.images == 0) {
                // 没有可压的图片就不落盘：纯文字 PDF 重写一遍往往还会略微变大
                return new Result(null, originalBytes, originalBytes, 0);
            }

            Path target = FileNames.uniqueTarget(parent, base + "-压缩.pdf");
            try {
                // 只设了权限密码、能直接打开的 PDF：保存前必须显式去掉加密字典，
                // 否则 COSWriter 会拒绝写出（提示 setAllSecurityToBeRemoved）。
                // 需要打开密码的文档在 Loader 阶段就已经抛异常，走不到这里。
                document.setAllSecurityToBeRemoved(true);
                document.save(target.toFile());
            } catch (IOException e) {
                deleteQuietly(target);
                throw new ConversionException("写出压缩 PDF 失败：" + reason(e), e);
            }
            long compressedBytes;
            try {
                compressedBytes = Files.size(target);
            } catch (IOException e) {
                deleteQuietly(target);
                throw new ConversionException("读取压缩结果大小失败：" + reason(e), e);
            }
            if (compressedBytes >= originalBytes) {
                deleteQuietly(target);
                return new Result(null, originalBytes, compressedBytes, stats.images);
            }
            return new Result(target, originalBytes, compressedBytes, stats.images);
        } catch (ConversionException alreadyReported) {
            throw alreadyReported;
        } catch (InvalidPasswordException e) {
            throw new ConversionException("PDF 已加密，请先解除密码再压缩", e);
        } catch (IOException | RuntimeException e) {
            throw new ConversionException("压缩 PDF 失败：" + reason(e), e);
        }
    }

    /** 该文件是不是 PDF（按扩展名判断，不读内容）。 */
    private static boolean isPdf(Path file) {
        return ".pdf".equals(FileNames.extension(file.getFileName().toString()));
    }

    /** 逐页处理资源字典；表单 XObject 里的图片也在它的资源里，递归进去。 */
    private static void recompress(PDDocument document, PDResources resources, Level level,
                                   Set<COSBase> seen, Stats stats, int depth) {
        if (resources == null || depth > MAX_DEPTH) {
            return;
        }
        COSDictionary xobjects = resources.getCOSObject().getCOSDictionary(COSName.XOBJECT);
        if (xobjects == null) {
            return;
        }
        List<COSName> names = new ArrayList<>();
        for (COSName name : resources.getXObjectNames()) {
            names.add(name);
        }
        for (COSName name : names) {
            PDXObject object;
            try {
                object = resources.getXObject(name);
            } catch (IOException | RuntimeException e) {
                continue;
            }
            if (object instanceof PDImageXObject image) {
                replace(document, xobjects, name, image, level, seen, stats);
            } else if (object instanceof PDFormXObject form) {
                recompress(document, form.getResources(), level, seen, stats, depth + 1);
            }
        }
    }

    /** 把一张图片换成缩小、重编码后的 JPEG；换不了就原样留着。 */
    private static void replace(PDDocument document, COSDictionary xobjects, COSName name,
                                PDImageXObject image, Level level, Set<COSBase> seen, Stats stats) {
        COSDictionary dict = image.getCOSObject();
        if (!seen.add(dict)) {
            return;
        }
        // 透明遮罩、颜色键遮罩、模板图（印章 / 蒙版）都不动：缩放后遮罩对不上
        if (dict.containsKey(COSName.SMASK) || dict.containsKey(COSName.MASK) || image.isStencil()) {
            return;
        }
        int width = image.getWidth();
        int height = image.getHeight();
        if (width < MIN_SIDE || height < MIN_SIDE) {
            return;
        }

        int longer = Math.max(width, height);
        int shorter = Math.min(width, height);
        // 极端长条图（长截图打成的 PDF）缩最长边会把短边压成几十像素，只重编码不缩
        boolean resize = longer > level.maxSide() && shorter * 3L >= longer;
        long originalBytes = lengthOf(dict);
        if (!resize && originalBytes > 0 && originalBytes < level.minBytes()) {
            return;
        }

        BufferedImage pixels;
        try {
            pixels = image.getImage();
        } catch (Exception e) {
            // 少见的色彩空间或解码器缺失：跳过这一张，整份文件照常压
            return;
        }
        if (pixels == null) {
            return;
        }

        BufferedImage rendered = resize ? scale(pixels, level.maxSide()) : pixels;
        try {
            PDImageXObject compressed = JPEGFactory.createFromImage(
                    document, toOpaque(rendered), level.quality());
            xobjects.setItem(name, compressed.getCOSObject());
            stats.images++;
        } catch (Exception e) {
            // 单张图重编码失败不影响其它图片
        }
    }

    /** 读图片流在文件里的字节数；拿不到就返回 0（当作「值得试一次」）。 */
    private static long lengthOf(COSDictionary dict) {
        COSBase value = dict.getDictionaryObject(COSName.LENGTH);
        return value instanceof COSNumber number ? number.longValue() : 0;
    }

    /** 等比缩小到最长边不超过 {@code maxSide}。 */
    private static BufferedImage scale(BufferedImage source, int maxSide) {
        int width = source.getWidth();
        int height = source.getHeight();
        int longer = Math.max(width, height);
        if (longer <= maxSide) {
            return source;
        }
        double factor = maxSide / (double) longer;
        int targetWidth = Math.max(1, (int) Math.round(width * factor));
        int targetHeight = Math.max(1, (int) Math.round(height * factor));
        BufferedImage output = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = output.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, targetWidth, targetHeight);
            graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            graphics.dispose();
        }
        return output;
    }

    /** JPEG 没有透明通道：先铺白底再画，带 alpha 的图才不会变成黑块。 */
    private static BufferedImage toOpaque(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_RGB && !source.getColorModel().hasAlpha()) {
            return source;
        }
        BufferedImage canvas = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = canvas.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, source.getWidth(), source.getHeight());
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return canvas;
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // 删不掉只是留了个多余文件，不影响主流程
        }
    }

    private static String reason(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    /** 一次压缩里的可变计数。 */
    private static final class Stats {
        private int images;
    }
}
