package com.daliwan.tool.core;

import com.daliwan.tool.core.doc.ConversionException;
import com.daliwan.tool.util.IcoEncoder;
import com.daliwan.tool.util.PngEncoder;
import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.parser.resources.ResourcePolicy;
import com.github.weisj.jsvg.view.FloatSize;
import com.github.weisj.jsvg.view.ViewBox;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/**
 * SVG → Windows 图标（{@code .ico}）。
 *
 * <p>一份 ICO 里同时塞七档尺寸（16 / 24 / 32 / 48 / 64 / 128 / 256），
 * 系统在不同场景（任务栏、资源管理器大图标、桌面快捷方式）会自己挑最合适的那张，
 * 所以转换只产出**一个文件**，不用让用户选尺寸。
 *
 * <p>渲染用 jsvg（纯 Java + Java2D）：把 SVG 直接画进 {@code size × size} 的透明画布。
 * 传 {@code ViewBox(0, 0, size, size)} 时 jsvg 会按 SVG 自己的 {@code preserveAspectRatio}
 * 默认值（{@code xMidYMid meet}）等比缩放并居中——非正方形的 SVG 不会被拉扁，
 * 而是四周留透明边。这正是图标该有的行为，无需自己算 fit 矩形。
 *
 * <p>安全上用 {@link ResourcePolicy#DENY_EXTERNAL}：允许文档内引用与内嵌
 * {@code data:} 图片，但拒绝绝对 URL / 任意文件路径，配合 jsvg 默认不展开 XML 实体、
 * 不支持脚本，离线转换不会偷偷联网或读别的文件。
 *
 * <p>也支持 {@code .svgz}（gzip 压缩的 SVG）——图标素材里挺常见。
 */
public final class SvgToIcoConverter {

    /** 命令行开关，与右键菜单动词一致。 */
    public static final String FLAG = "--svg-to-ico";

    /** 产出文件的扩展名（带点）。 */
    public static final String EXTENSION = ".ico";

    /** 能读的扩展名；右键菜单挂的也是这一份。 */
    private static final List<String> EXTENSIONS = List.of(".svg", ".svgz");

    /**
     * 一套标准的 Windows 图标尺寸。0 号位从 16 起：小于 16 的图标没有实际用途，
     * 256 是 ICO 单条目的上限（目录里宽高字节写 0 表示 256）。
     */
    public static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    /** 单个源文件上限；超过这个体量的 SVG 基本是误拖进来的大文件，先挡掉。 */
    private static final long MAX_SOURCE_BYTES = 8L * 1024 * 1024;

    private SvgToIcoConverter() {
    }

    /** 能转换的扩展名（小写、带点）。 */
    public static List<String> extensions() {
        return EXTENSIONS;
    }

    /** 提示文案里的格式列表。 */
    public static String supportedExtensions() {
        return String.join(" / ", EXTENSIONS);
    }

    /** 图标里包含的尺寸，供界面与文档展示。 */
    public static String sizesSummary() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < SIZES.length; i++) {
            if (i > 0) {
                text.append(" / ");
            }
            text.append(SIZES[i]);
        }
        return text.toString();
    }

    /** 按文件名判断，便于测试与菜单侧校验。 */
    public static boolean isSupported(String fileName) {
        if (fileName == null) {
            return false;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        return EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    /** 这个文件是不是本功能管的格式。 */
    public static boolean isSupported(Path file) {
        return file != null && isSupported(file.getFileName().toString());
    }

    /**
     * 把一份 SVG 转成 ICO。失败抛 {@link ConversionException}，消息可直接给用户看。
     */
    public static void convert(Path source, Path target) throws ConversionException {
        if (!Files.isRegularFile(source)) {
            throw new ConversionException("文件不存在或已被移动");
        }
        if (!isSupported(source)) {
            throw new ConversionException("只支持 " + supportedExtensions() + " 文件");
        }
        SVGDocument document = load(source);

        List<IcoEncoder.Image> images = new ArrayList<>(SIZES.length);
        for (int size : SIZES) {
            images.add(new IcoEncoder.Image(size, renderPng(document, size)));
        }
        try {
            IcoEncoder.write(target, images);
        } catch (IOException | RuntimeException e) {
            throw new ConversionException("写出 ICO 失败：" + describe(e), e);
        }
    }

    /** 读并解析 SVG；{@code .svgz} 或 gzip 魔数自动解压。 */
    private static SVGDocument load(Path source) throws ConversionException {
        try {
            long bytes = Files.size(source);
            if (bytes > MAX_SOURCE_BYTES) {
                throw new ConversionException("SVG 文件超过 8 MB，可能不是图标素材");
            }
            byte[] data = Files.readAllBytes(source);
            InputStream stream = new ByteArrayInputStream(data);
            if (isGzip(source, data)) {
                stream = new GZIPInputStream(stream);
            }
            LoaderContext context = LoaderContext.builder()
                    .externalResourcePolicy(ResourcePolicy.DENY_EXTERNAL)
                    .build();
            SVGDocument document;
            try (InputStream input = stream) {
                // 传源文件 URI 是为了让文档内的相对引用有基准；
                // DENY_EXTERNAL 会挡住绝对 URL 与任意文件路径
                document = new SVGLoader().load(input, source.toUri(), context);
            }
            if (document == null) {
                throw new ConversionException("这份文件不是有效的 SVG");
            }
            FloatSize size = document.size();
            if (!Float.isFinite(size.width) || !Float.isFinite(size.height)
                    || size.width <= 0 || size.height <= 0) {
                throw new ConversionException("SVG 没有可渲染的尺寸（缺少 width/height 与 viewBox）");
            }
            return document;
        } catch (ConversionException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ConversionException("读取 SVG 失败：" + describe(e), e);
        }
    }

    /** 扩展名是 .svgz，或者内容以 gzip 魔数 1f 8b 开头（有些 .svg 其实是压缩过的）。 */
    private static boolean isGzip(Path source, byte[] data) {
        if (source.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".svgz")) {
            return true;
        }
        return data.length >= 2 && (data[0] & 0xFF) == 0x1F && (data[1] & 0xFF) == 0x8B;
    }

    /** 把 SVG 渲染成指定边长的 PNG 字节；画布初始全透明。 */
    private static byte[] renderPng(SVGDocument document, int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,
                    RenderingHints.VALUE_STROKE_PURE);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION,
                    RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
            document.render(null, graphics, new ViewBox(0, 0, size, size));
        } finally {
            graphics.dispose();
        }
        int[] pixels = image.getRGB(0, 0, size, size, null, 0, size);
        return PngEncoder.encode(pixels, size, size);
    }

    private static String describe(Exception e) {
        return e.getMessage() == null || e.getMessage().isBlank()
                ? e.getClass().getSimpleName()
                : e.getMessage();
    }
}
