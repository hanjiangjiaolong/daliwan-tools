package com.daliwan.tool.core.doc;

import com.daliwan.tool.util.FileNames;
import com.daliwan.tool.util.PngEncoder;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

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

    /** 默认渲染分辨率。 */
    public static final int DEFAULT_DPI = 150;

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
