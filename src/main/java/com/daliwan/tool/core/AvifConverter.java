package com.daliwan.tool.core;

import com.daliwan.tool.core.doc.ConversionException;
import com.daliwan.tool.util.PngEncoder;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * AVIF → JPG / PNG。
 *
 * <p>AVIF 用 AV1 编码，JDK 自带的 ImageIO 完全不认它（拿不到 reader 就返回 null），
 * 所以这里依赖的 {@code avif-imageio-native-reader} 把 libavif + libdav1d 编译成
 * JNI 库并注册成 ImageIO 插件——对调用方来说还是普通的 {@code ImageIO.read}，
 * 只是能读到 .avif 了。
 *
 * <p>两个目标格式的差别只有一处：<b>JPG 没有透明通道</b>。带 alpha 的图直接写 JPG
 * 会得到黑底（Java2D 把透明像素当黑色），所以先铺一层白底再画；PNG 原样保留 alpha。
 *
 * <p>动图（AVIF 也支持多帧）只取第一帧，不生成序列。
 *
 * <p><b>上游 0.1.0 的 bug</b>：带 alpha 的图解码出来后四个通道整体错开一位
 * （读到的 {@code r,g,b,a} 实际是 {@code A,R,G,B}），不透明的图正常。实测：
 * 源 RGBA(10,60,110,200) 读出来是 (200,9,61,109)。这是结构性的（reader 建
 * DataBuffer 时把 AC 分量当成了颜色通道），每张带透明的图都会中招，所以在
 * {@link #restoreAlphaChannels} 里统一转回来。上游发布新版后删掉这一步即可。
 */
public final class AvifConverter {

    /** 能读的扩展名；右键菜单挂的也是这一份，避免菜单与能力对不上。 */
    private static final List<String> EXTENSIONS = List.of(".avif");

    /** JPG 的质量。0.92 在肉眼无损与体积之间比较平衡，再高只是把文件撑大。 */
    private static final float JPEG_QUALITY = 0.92f;

    /** 转换目标格式。 */
    public enum Target {

        /** 转 JPG：有透明的地方铺白底。 */
        JPG("转 JPG", ".jpg", "--avif-to-jpg"),

        /** 转 PNG：保留透明通道。 */
        PNG("转 PNG", ".png", "--avif-to-png");

        private final String label;
        private final String extension;
        private final String flag;

        Target(String label, String extension, String flag) {
            this.label = label;
            this.extension = extension;
            this.flag = flag;
        }

        /** 菜单与提示里用的名字。 */
        public String label() {
            return label;
        }

        /** 产出文件的扩展名（带点）。 */
        public String extension() {
            return extension;
        }

        /** 命令行开关。 */
        public String flag() {
            return flag;
        }

        /** 按命令行开关找目标格式；不是本功能的开关返回 null。 */
        public static Target fromFlag(String flag) {
            for (Target target : values()) {
                if (target.flag.equals(flag)) {
                    return target;
                }
            }
            return null;
        }
    }

    private AvifConverter() {
    }

    /** 本功能的全部命令行开关，顺序与右键子菜单一致。 */
    public static List<String> flags() {
        return List.of(Target.JPG.flag(), Target.PNG.flag());
    }

    /** 能转换的扩展名（小写、带点）。 */
    public static List<String> extensions() {
        return EXTENSIONS;
    }

    /** 提示文案里的格式列表。 */
    public static String supportedExtensions() {
        return String.join(" / ", EXTENSIONS);
    }

    /** 这个文件是不是本功能管的格式。 */
    public static boolean isSupported(Path file) {
        return file != null && isSupported(file.getFileName().toString());
    }

    /** 按文件名判断，便于测试与菜单侧校验。 */
    public static boolean isSupported(String fileName) {
        if (fileName == null) {
            return false;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        return EXTENSIONS.stream().anyMatch(lower::endsWith);
    }

    /**
     * 当前运行环境能不能真的读 AVIF。
     *
     * <p>只查 ImageIO 注册表：插件是自动发现的，查得到就说明类在、SPI 合过；
     * 原生库要等真正读图时才加载，那时候失败会以异常形式抛出来（比在这里猜准确）。
     */
    public static boolean isAvailable() {
        return ImageIO.getImageReadersBySuffix("avif").hasNext();
    }

    /** 读 AVIF、按目标格式写出去。失败抛 {@link ConversionException}，消息可直接给用户看。 */
    public static void convert(Path source, Path target, Target format) throws ConversionException {
        BufferedImage image = decode(source);
        switch (format) {
            case JPG -> writeJpeg(image, target);
            case PNG -> writePng(image, target);
        }
    }

    /** 解码成 BufferedImage；读不出来时把原因说清楚（插件缺失 / 文件不是 AVIF / 文件坏了）。 */
    private static BufferedImage decode(Path source) throws ConversionException {
        if (!Files.isRegularFile(source)) {
            throw new ConversionException("文件不存在或已被移动");
        }
        if (!isAvailable()) {
            throw new ConversionException("AVIF 解码组件不可用（需要 Java 17 及以上运行环境）");
        }
        try {
            BufferedImage image = ImageIO.read(source.toFile());
            if (image == null) {
                throw new ConversionException("这份文件不是可识别的 AVIF 图片");
            }
            return restoreAlphaChannels(image);
        } catch (IOException | RuntimeException e) {
            String message = e.getMessage() == null || e.getMessage().isBlank()
                    ? e.getClass().getSimpleName()
                    : e.getMessage();
            throw new ConversionException("读取 AVIF 失败：" + message, e);
        }
    }

    /**
     * 把带 alpha 的图从「错开一位」还原成正常的 ARGB。
     *
     * <p>不带 alpha 的图原样返回：那条路径上游是对的，多绕一圈只会引入误差。
     */
    private static BufferedImage restoreAlphaChannels(BufferedImage decoded) {
        if (!decoded.getColorModel().hasAlpha()) {
            return decoded;
        }
        int width = decoded.getWidth();
        int height = decoded.getHeight();
        int[] pixels = decoded.getRGB(0, 0, width, height, null, 0, width);
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int r = (pixel >> 16) & 0xFF;   // 实际是 A
            int g = (pixel >> 8) & 0xFF;    // 实际是 R
            int b = pixel & 0xFF;           // 实际是 G
            int a = (pixel >>> 24) & 0xFF;  // 实际是 B
            pixels[i] = (r << 24) | (g << 16) | (b << 8) | a;
        }
        BufferedImage fixed = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        fixed.setRGB(0, 0, width, height, pixels, 0, width);
        return fixed;
    }

    /** 写 JPG：先铺白底再画，透明区域不会变成黑块。 */
    private static void writeJpeg(BufferedImage image, Path target) throws ConversionException {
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
            throw new ConversionException("当前运行环境没有 JPEG 编码器");
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(target.toFile())) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            writer.setOutput(output);
            writer.write(null, new IIOImage(canvas, null, null), param);
        } catch (IOException | RuntimeException e) {
            throw new ConversionException("写出 JPG 失败：" + describe(e), e);
        } finally {
            writer.dispose();
        }
    }

    /** 写 PNG：走项目自带的 PngEncoder（ARGB 直出，不依赖 ImageIO 的写出插件）。 */
    private static void writePng(BufferedImage image, Path target) throws ConversionException {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        try {
            PngEncoder.write(target, pixels, width, height);
        } catch (IOException e) {
            throw new ConversionException("写出 PNG 失败：" + describe(e), e);
        }
    }

    private static String describe(Exception e) {
        return e.getMessage() == null || e.getMessage().isBlank()
                ? e.getClass().getSimpleName()
                : e.getMessage();
    }
}
