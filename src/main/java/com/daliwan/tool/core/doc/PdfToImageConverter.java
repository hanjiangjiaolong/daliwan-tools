package com.daliwan.tool.core.doc;

import com.daliwan.tool.util.FileNames;
import com.daliwan.tool.util.PngEncoder;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PDF → 图片：把每一页渲染成 PNG。
 *
 * <p>输出位置按「页数」分两种形态，这是刻意的：
 * <ul>
 *   <li><b>一页</b>：直接放源 PDF 同目录，{@code 合同.pdf → 合同.png}——
 *       只有一张图，再多造一层文件夹纯属添乱；</li>
 *   <li><b>多页</b>：在同目录下建一个与 PDF 同名的文件夹，{@code 合同.pdf → 合同\合同-01.png}。
 *       几十张图摊在桌面上会盖住所有文件，收进一个文件夹才干净。</li>
 * </ul>
 *
 * <p>同名一律不覆盖：文件夹或图片已存在时追加 {@code (1)}、{@code (2)}（走
 * {@link FileNames#uniqueTarget}），重复转同一份文件不会把上一次的结果冲掉。
 *
 * <p>分辨率取 {@value #DEFAULT_DPI} DPI：A4 约 1240×1754，屏幕上看清晰、打印也够用，
 * 单页 PNG 通常几百 KB。再高只是变重——PDF 转图片的常见用途是贴文档、传聊天工具，
 * 不是印刷制版。
 */
public final class PdfToImageConverter {

    /** 右键菜单与命令行用的开关。 */
    public static final String FLAG = "--to-image";

    /** 「转长图」的开关：所有页纵向拼成一张 PNG，而不是一页一张。 */
    public static final String LONG_FLAG = "--to-long-image";

    /** 默认渲染分辨率。 */
    public static final int DEFAULT_DPI = 150;

    /** 长图默认分辨率：整张图是几页拼起来的，比逐页导出略低一档更实用。 */
    public static final int LONG_DEFAULT_DPI = 120;

    /**
     * 长图允许的最大高度（像素）。拼接改成逐行流式写盘后，内存不再随页数增长；
     * 但一张几十万像素高的图大多数看图软件和浏览器根本打不开，所以按高度留个上限：
     * 超出先降 DPI，降到 {@link #LONG_MIN_DPI} 仍超才提示分批。
     */
    private static final int LONG_MAX_HEIGHT = 60_000;

    /** 长图最低分辨率：再低就看不清了。 */
    private static final int LONG_MIN_DPI = 40;

    /** 分辨率下限与上限：低于 36 看不清，高于 600 一页就是几十 MB。 */
    private static final int MIN_DPI = 36;
    private static final int MAX_DPI = 600;

    private PdfToImageConverter() {
    }

    /**
     * 转换结果。
     *
     * @param directory 图片所在的目录（单页时就是 PDF 所在目录）
     * @param images    生成的图片，顺序与页码一致
     */
    public record Result(Path directory, List<Path> images) {

        /** 界面上该展示的路径：一张图就指那张图，多张图指文件夹。 */
        public Path displayPath() {
            return images.size() == 1 ? images.get(0) : directory;
        }
    }

    /** 该文件是不是 PDF（按扩展名判断，不读内容）。 */
    public static boolean isPdf(Path file) {
        if (file == null || file.getFileName() == null) {
            return false;
        }
        return ".pdf".equals(FileNames.extension(file.getFileName().toString()));
    }

    /** 按默认分辨率转一份 PDF。 */
    public static Result convert(Path pdf) throws ConversionException {
        return convert(pdf, DEFAULT_DPI);
    }

    /**
     * 转一份 PDF：逐页渲染，一页一个 PNG。
     *
     * @param pdf 源 PDF
     * @param dpi 渲染分辨率
     * @return 生成的图片及其所在目录
     * @throws ConversionException 文件不存在、不是 PDF、加密打不开或渲染失败
     */
    public static Result convert(Path pdf, int dpi) throws ConversionException {
        if (pdf == null || !Files.isRegularFile(pdf)) {
            throw new ConversionException("文件不存在或已被移动");
        }
        if (!isPdf(pdf)) {
            throw new ConversionException("不是 PDF 文件");
        }
        if (dpi < MIN_DPI || dpi > MAX_DPI) {
            throw new ConversionException("分辨率需要在 " + MIN_DPI + "~" + MAX_DPI + " DPI 之间");
        }
        Path absolute = pdf.toAbsolutePath();
        Path parent = absolute.getParent();
        String base = FileNames.baseName(absolute.getFileName().toString());

        try (PDDocument document = Loader.loadPDF(absolute.toFile())) {
            int pages = document.getNumberOfPages();
            if (pages == 0) {
                throw new ConversionException("这份 PDF 里没有页面");
            }
            // 多页时才建文件夹：只有一页就直接落在 PDF 旁边
            Path directory = pages == 1 ? parent : FileNames.uniqueTarget(parent, base);
            if (pages > 1) {
                Files.createDirectories(directory);
            }
            // 页码补零到总页数的位数：12 页是 01~12，356 页是 001~356，资源管理器里排序不会乱
            int digits = String.valueOf(pages).length();
            PDFRenderer renderer = new PDFRenderer(document);
            List<Path> images = new ArrayList<>(pages);
            for (int index = 0; index < pages; index++) {
                BufferedImage image = renderer.renderImageWithDPI(index, dpi, ImageType.RGB);
                Path target = pages == 1
                        ? FileNames.uniqueTarget(parent, base + ".png")
                        : directory.resolve(base + "-"
                                + String.format(Locale.ROOT, "%0" + digits + "d", index + 1) + ".png");
                writePng(image, target);
                images.add(target);
            }
            return new Result(directory, List.copyOf(images));
        } catch (ConversionException alreadyReported) {
            throw alreadyReported;
        } catch (IOException | RuntimeException error) {
            throw new ConversionException("渲染失败：" + reason(error), error);
        }
    }

    // ------------------------------------------------------------ 转长图

    /** 按默认分辨率把一份 PDF 的所有页纵向拼成一张长图。 */
    public static Path convertLong(Path pdf) throws ConversionException {
        return convertLong(pdf, LONG_DEFAULT_DPI);
    }

    /**
     * 把所有页纵向拼成一张 PNG。
     *
     * <p>页宽不一致时按最大宽度对齐、每页水平居中，两侧留白；背景统一填白。
     * 拼接要在内存里先开一张整图，所以按 {@link #LONG_PIXEL_BUDGET} 自动降分辨率，
     * 降到底还放不下就明确报错，不硬撑到 OOM。
     *
     * @param pdf 源 PDF
     * @param dpi 期望分辨率（会按像素预算自动下调）
     * @return 生成的 PNG 路径（与 PDF 同目录，名称加「-长图」后缀）
     */
    public static Path convertLong(Path pdf, int dpi) throws ConversionException {
        if (pdf == null || !Files.isRegularFile(pdf)) {
            throw new ConversionException("文件不存在或已被移动");
        }
        if (!isPdf(pdf)) {
            throw new ConversionException("不是 PDF 文件");
        }
        if (dpi < MIN_DPI || dpi > MAX_DPI) {
            throw new ConversionException("分辨率需要在 " + MIN_DPI + "~" + MAX_DPI + " DPI 之间");
        }
        Path absolute = pdf.toAbsolutePath();
        Path parent = absolute.getParent();
        String base = FileNames.baseName(absolute.getFileName().toString());

        try (PDDocument document = Loader.loadPDF(absolute.toFile())) {
            int pages = document.getNumberOfPages();
            if (pages == 0) {
                throw new ConversionException("这份 PDF 里没有页面");
            }
            int effectiveDpi = fitDpiForHeight(document, pages, dpi);
            int[] widths = new int[pages];
            int[] heights = new int[pages];
            int[] startY = new int[pages];
            int totalHeight = 0;
            int maxWidth = 0;
            for (int index = 0; index < pages; index++) {
                Size size = pixelSize(document.getPage(index), effectiveDpi);
                widths[index] = size.width();
                heights[index] = size.height();
                startY[index] = totalHeight;
                totalHeight += size.height();
                maxWidth = Math.max(maxWidth, size.width());
            }

            Path target = FileNames.uniqueTarget(parent, base + "-长图.png");
            writeLongImage(document, target, effectiveDpi, widths, heights, startY, maxWidth, totalHeight);
            return target;
        } catch (ConversionException alreadyReported) {
            throw alreadyReported;
        } catch (IOException | RuntimeException error) {
            throw new ConversionException("生成长图失败：" + reason(error), error);
        }
    }

    /** 在「总高度上限」内能接受的最大 DPI；连最低 DPI 都放不下才报错。 */
    private static int fitDpiForHeight(PDDocument document, int pages, int requestedDpi)
            throws IOException, ConversionException {
        int dpi = requestedDpi;
        while (dpi >= LONG_MIN_DPI) {
            long totalHeight = 0;
            for (int index = 0; index < pages; index++) {
                totalHeight += pixelSize(document.getPage(index), dpi).height();
            }
            if (totalHeight <= LONG_MAX_HEIGHT) {
                return dpi;
            }
            dpi = (int) Math.floor(dpi * 0.85);
        }
        long totalHeight = 0;
        for (int index = 0; index < pages; index++) {
            totalHeight += pixelSize(document.getPage(index), LONG_MIN_DPI).height();
        }
        throw new ConversionException("这份 PDF 共 " + pages + " 页，按最低 " + LONG_MIN_DPI
                + " DPI 纵向拼成一张也有 " + totalHeight + " 像素高（超过 " + LONG_MAX_HEIGHT
                + "），一张图打开会失败；请分批转换，或改用「转图片」一页一张");
    }

    /**
     * 逐行流式写长图：按 y 顺序回调，内部只缓存「当前页」，换页时才渲染下一页。
     * 内存占用是一页加一行，几十页也不会因为整张 {@code int[]} 而 OOM。
     */
    private static void writeLongImage(PDDocument document, Path target, int dpi,
            int[] widths, int[] heights, int[] startY, int maxWidth, int totalHeight) throws IOException {
        PDFRenderer renderer = new PDFRenderer(document);
        PngEncoder.RowSource source = new PngEncoder.RowSource() {
            private int currentIndex = -1;
            private BufferedImage current;

            @Override
            public void readRow(int y, int[] row) {
                int index = currentIndex < 0 ? 0 : currentIndex;
                while (index < startY.length - 1 && y >= startY[index + 1]) {
                    index++;
                }
                if (index != currentIndex) {
                    try {
                        BufferedImage rendered = renderer.renderImageWithDPI(index, dpi, ImageType.RGB);
                        current = fit(rendered, widths[index], heights[index]);
                    } catch (IOException e) {
                        // RowSource 不声明受检异常，包成运行时异常抛出，外层统一转成 ConversionException
                        throw new RuntimeException(e);
                    }
                    currentIndex = index;
                }
                int localY = y - startY[index];
                int x0 = (maxWidth - widths[index]) / 2;
                current.getRGB(0, localY, widths[index], 1, row, x0, widths[index]);
            }
        };
        PngEncoder.write(target, maxWidth, totalHeight, source);
    }

    /** 渲染尺寸与预估差一两像素时缩放到预估格子，保证页与页严丝合缝。 */
    private static BufferedImage fit(BufferedImage source, int width, int height) {
        if (source.getWidth() == width && source.getHeight() == height) {
            return source;
        }
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = out.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();
        return out;
    }

    /** 一页在指定 DPI 下的像素尺寸（已考虑页面旋转）。 */
    private static Size pixelSize(PDPage page, int dpi) {
        PDRectangle box = page.getCropBox();
        float width = box.getWidth();
        float height = box.getHeight();
        int rotation = page.getRotation();
        if (rotation == 90 || rotation == 270) {
            float swap = width;
            width = height;
            height = swap;
        }
        double scale = dpi / 72.0;
        return new Size(
                (int) Math.max(1, Math.round(width * scale)),
                (int) Math.max(1, Math.round(height * scale)));
    }

    private record Size(int width, int height) {
    }

    /**
     * 把渲染出的一页写成 PNG。
     *
     * <p>不用 {@code ImageIO.write}：它的编码器靠 SPI 服务发现注册，打 fat jar 时
     * 少合并一个 {@code META-INF/services} 就编不出图，而且找不到编码器时只是静默
     * 返回 false（见 {@link PngEncoder} 的说明）。像素按 {@code 0xAARRGGBB} 取出来
     * 交给自带的编码器，行为可控。
     */
    private static void writePng(BufferedImage image, Path target) throws IOException {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] argb = image.getRGB(0, 0, width, height, null, 0, width);
        PngEncoder.write(target, argb, width, height);
    }

    /** 异常消息只取第一句，别把整段堆栈塞进弹窗。 */
    private static String reason(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) {
            return error.getClass().getSimpleName();
        }
        return message.lines().findFirst().orElse(message).trim();
    }
}
