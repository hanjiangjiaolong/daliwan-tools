package com.daliwan.tool.core.doc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 图片压缩：不透明转 JPEG、带透明保 PNG、超大缩尺寸、压不动跳过。
 *
 * <p>断言只看「变小 / 格式 / 尺寸 / 透明」这些可复现的事实，不锁死具体字节数。
 */
class ImageCompressConverterTest {

    /** 噪声图：JPEG/PNG 都压不太动，便于观察压缩前后的比例。 */
    private BufferedImage noisy(int width, int height) {
        Random random = new Random(7);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, random.nextInt(0xFFFFFF));
            }
        }
        return image;
    }

    private Path writeJpeg(Path dir, String name, int width, int height, float quality) throws Exception {
        Path file = dir.resolve(name);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file.toFile())) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(noisy(width, height), null, null), param);
        } finally {
            writer.dispose();
        }
        return file;
    }

    @Test
    @DisplayName("不透明 JPEG：压成更小的 JPEG，尺寸不变")
    void compressesOpaqueJpeg(@TempDir Path dir) throws Exception {
        Path source = writeJpeg(dir, "照片.jpg", 1000, 800, 1.0f);
        long original = Files.size(source);

        ImageCompressConverter.Result result = ImageCompressConverter.convert(source);

        assertTrue(result.compressed(), "应当生成更小的文件");
        assertTrue(result.output().getFileName().toString().endsWith("-压缩.jpg"));
        assertTrue(result.compressedBytes() < original, "压缩后应更小");
        assertTrue(result.savedPercent() > 0);
        BufferedImage out = ImageIO.read(result.output().toFile());
        assertEquals(1000, out.getWidth(), "尺寸不该变");
        assertEquals(800, out.getHeight());
    }

    @Test
    @DisplayName("带真透明的 PNG：仍输出 PNG，透明通道保留")
    void keepsTransparency(@TempDir Path dir) throws Exception {
        // 普通比例（非长条）的半透明大图：缩到 4096 后体积降，且必须仍是 PNG、保透明
        BufferedImage image = new BufferedImage(5000, 3500, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 3500; y++) {
            for (int x = 0; x < 5000; x++) {
                image.setRGB(x, y, (120 << 24) | ((x * 255 / 5000) << 16) | ((y * 255 / 3500) << 8) | 128);
            }
        }
        Path source = dir.resolve("透明.png");
        ImageIO.write(image, "png", source.toFile());

        ImageCompressConverter.Result result = ImageCompressConverter.convert(source);

        assertTrue(result.compressed(), "5000 宽应缩到 4096 后变小");
        assertTrue(result.output().getFileName().toString().endsWith("-压缩.png"));
        BufferedImage out = ImageIO.read(result.output().toFile());
        assertEquals(4096, out.getWidth(), "最长边缩到 4096");
        assertTrue((out.getRGB(10, 10) >>> 24) < 255, "透明通道应保留");
    }

    @Test
    @DisplayName("普通超大图：最长边缩到 4096")
    void shrinksOversized(@TempDir Path dir) throws Exception {
        Path source = writeJpeg(dir, "大图.jpg", 5000, 3000, 1.0f);

        ImageCompressConverter.Result result = ImageCompressConverter.convert(source);

        assertTrue(result.compressed());
        BufferedImage out = ImageIO.read(result.output().toFile());
        assertEquals(4096, out.getWidth());
        assertEquals(2458, out.getHeight()); // 3000 × 4096 / 5000 ≈ 2458
    }

    @Test
    @DisplayName("长图（极端长条）不缩尺寸，只做质量压缩")
    void keepsLongImageSize(@TempDir Path dir) throws Exception {
        Path source = writeJpeg(dir, "长图.jpg", 800, 6000, 1.0f);

        ImageCompressConverter.Result result = ImageCompressConverter.convert(source);

        assertTrue(result.compressed(), "长图应只靠质量压缩变小");
        BufferedImage out = ImageIO.read(result.output().toFile());
        assertEquals(800, out.getWidth(), "长图宽度不能缩");
        assertEquals(6000, out.getHeight(), "长图高度不能缩");
    }

    @Test
    @DisplayName("白底黑字的文档/截图：二值化成 1 位 PNG，体积大幅减小")
    void binarizesDocumentLikeImage(@TempDir Path dir) throws Exception {
        int w = 1000;
        int h = 6000;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,
                java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(java.awt.Color.BLACK);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 16));
        for (int i = 0; i < 110; i++) {
            g.drawString("The quick brown fox jumps over the lazy dog 0123456789", 20, 40 + i * 52);
        }
        g.dispose();
        Path source = dir.resolve("文档.png");
        ImageIO.write(img, "png", source.toFile());
        long original = Files.size(source);

        ImageCompressConverter.Result result = ImageCompressConverter.convert(source);

        assertTrue(result.compressed(), "文档图应二值化变小");
        assertTrue(result.output().getFileName().toString().endsWith("-压缩.png"));
        assertTrue(result.compressedBytes() < original);
        BufferedImage out = ImageIO.read(result.output().toFile());
        assertEquals(w, out.getWidth());
        assertEquals(h, out.getHeight());
        assertEquals(1, out.getColorModel().getPixelSize(), "应是 1 位黑白图");
    }

    @Test
    @DisplayName("彩色文档（白底 + 红章）：走索引色 PNG，颜色保留、比 JPEG 小")
    void indexesColoredDocument(@TempDir Path dir) throws Exception {
        int w = 900;
        int h = 4000;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setColor(Color.BLACK);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 16));
        for (int i = 0; i < 70; i++) {
            g.drawString("The quick brown fox jumps over the lazy dog 0123456789", 20, 40 + i * 52);
        }
        g.setColor(new Color(200, 30, 40));
        g.fillOval(w - 220, h - 300, 200, 200);
        g.dispose();
        Path source = dir.resolve("报告.png");
        ImageIO.write(img, "png", source.toFile());

        ImageCompressConverter.Result result = ImageCompressConverter.convert(source,
                ImageCompressConverter.Level.NORMAL);

        assertTrue(result.compressed());
        assertTrue(result.output().getFileName().toString().endsWith("-压缩.png"),
                "文档类应当输出 PNG，而不是 JPEG");
        BufferedImage out = ImageIO.read(result.output().toFile());
        assertEquals(8, out.getColorModel().getPixelSize(), "索引色是 8 位下标");
        assertTrue(out.getColorModel() instanceof java.awt.image.IndexColorModel);

        // 印章还在：右下角那块应当有偏红的像素
        int rgb = out.getRGB(w - 120, h - 200);
        int r = (rgb >> 16) & 0xFF;
        int gg = (rgb >> 8) & 0xFF;
        assertTrue(r - gg > 40, "红色印章应保留颜色，实际 " + Integer.toHexString(rgb));

        // 文档图走索引色应该比 JPEG 更省：这正是绕开 JPEG 的理由
        Path jpeg = dir.resolve("对照.jpg");
        java.awt.image.BufferedImage canvas = new java.awt.image.BufferedImage(
                w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D painter = canvas.createGraphics();
        painter.drawImage(img, 0, 0, null);
        painter.dispose();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(jpeg.toFile())) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.82f);
            writer.write(null, new IIOImage(canvas, null, null), param);
        } finally {
            writer.dispose();
        }
        assertTrue(result.compressedBytes() < Files.size(jpeg),
                "索引色 PNG（" + result.compressedBytes() + "）应比 JPEG（" + Files.size(jpeg) + "）更小");
    }

    @Test
    @DisplayName("压缩档位：小体积比高质量更小，内容仍是同一张图")
    void levelsTradeSizeForQuality(@TempDir Path dir) throws Exception {
        int w = 600;
        int h = 3000;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        java.util.Random random = new java.util.Random(3);
        g.setColor(new Color(40, 90, 180));
        for (int i = 0; i < 400; i++) {
            g.fillRect(random.nextInt(w), random.nextInt(h), 40, 8);
        }
        g.dispose();
        Path source = dir.resolve("彩图.png");
        ImageIO.write(img, "png", source.toFile());

        ImageCompressConverter.Result high = ImageCompressConverter.convert(source,
                ImageCompressConverter.Level.HIGH);
        ImageCompressConverter.Result small = ImageCompressConverter.convert(source,
                ImageCompressConverter.Level.SMALL);

        assertTrue(high.compressed() && small.compressed());
        assertTrue(small.compressedBytes() <= high.compressedBytes(),
                "小体积不该比高质量更大：" + small.compressedBytes() + " vs " + high.compressedBytes());
        assertEquals(w, ImageIO.read(small.output().toFile()).getWidth(), "长图不缩宽度");
    }

    @Test
    @DisplayName("档位名字解析：认不出的回落成标准，大小写与空格都放过")
    void parsesLevelNames() {
        assertEquals(ImageCompressConverter.Level.SMALL, ImageCompressConverter.Level.parse("small"));
        assertEquals(ImageCompressConverter.Level.HIGH, ImageCompressConverter.Level.parse(" HIGH "));
        assertEquals(ImageCompressConverter.Level.NORMAL, ImageCompressConverter.Level.parse("超大"));
        assertEquals(ImageCompressConverter.Level.NORMAL, ImageCompressConverter.Level.parse(null));
    }

    @Test
    @DisplayName("已经很小、压完更大时跳过，不留更大的文件")
    void skipsWhenNoGain(@TempDir Path dir) throws Exception {
        Path source = writeJpeg(dir, "小图.jpg", 120, 120, 0.3f);

        ImageCompressConverter.Result result = ImageCompressConverter.convert(source);

        assertNull(result.output(), "压不动时不该产出文件");
        assertTrue(Files.isRegularFile(source), "原文件要留着");
        // 目录里不应该多出「-压缩」文件
        try (var list = Files.list(dir)) {
            assertTrue(list.noneMatch(p -> p.getFileName().toString().contains("-压缩")));
        }
    }

    @Test
    @DisplayName("不支持的格式、不存在的文件都给出可读提示")
    void rejectsBadInput(@TempDir Path dir) throws Exception {
        Path txt = Files.writeString(dir.resolve("说明.txt"), "hello");
        assertThrows(ConversionException.class, () -> ImageCompressConverter.convert(txt));

        assertThrows(ConversionException.class,
                () -> ImageCompressConverter.convert(dir.resolve("nope.jpg")));
    }

    @Test
    @DisplayName("扩展名清单覆盖常见位图，不含动图 GIF")
    void supportedExtensions() {
        var extensions = ImageCompressConverter.extensions();
        assertTrue(extensions.contains(".jpg"));
        assertTrue(extensions.contains(".png"));
        assertTrue(extensions.contains(".bmp"));
        assertTrue(extensions.contains(".tif"));
        assertTrue(!extensions.contains(".gif"), "动图不压缩");
        assertNotNull(ImageCompressConverter.supportedExtensions());
    }
}
