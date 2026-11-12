package com.daliwan.tool.core;

import com.daliwan.tool.core.doc.ConversionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AVIF 转 JPG / PNG。
 *
 * <p>用真文件解码（原生库就在 classpath 上），不做 mock：这条链最值得测的正是
 * 「原生库能不能加载、颜色与透明通道对不对」，mock 掉就什么都测不到了。
 */
class AvifConverterTest {

    /** 样本：64×48 纯色不透明，源色 (198, 74, 52)。 */
    private static final String OPAQUE = "/avif/opaque.avif";

    /** 样本：32×24 半透明，源色 (40, 120, 210, alpha 128)。 */
    private static final String ALPHA = "/avif/alpha.avif";

    @Test
    @DisplayName("只认 .avif，大小写不敏感")
    void recognizesExtension() {
        assertTrue(AvifConverter.isSupported("图.avif"));
        assertTrue(AvifConverter.isSupported("图.AVIF"));
        assertTrue(AvifConverter.isSupported(Path.of("C:\\截图\\a.Avif")));
        assertFalse(AvifConverter.isSupported("图.png"));
        assertFalse(AvifConverter.isSupported("avif"));
        assertFalse(AvifConverter.isSupported((String) null));
    }

    @Test
    @DisplayName("解码组件在 classpath 上时 isAvailable 为真")
    void decoderIsRegistered() {
        assertTrue(AvifConverter.isAvailable(), "应该能查到 avif 的 ImageIO reader");
    }

    @Test
    @DisplayName("转 JPG：尺寸不变、无透明通道、颜色与源图一致")
    void convertsToJpeg(@TempDir Path dir) throws Exception {
        Path source = copy(OPAQUE, dir, "opaque.avif");
        Path target = dir.resolve("opaque.jpg");

        AvifConverter.convert(source, target, AvifConverter.Target.JPG);

        BufferedImage image = ImageIO.read(target.toFile());
        assertEquals(64, image.getWidth());
        assertEquals(48, image.getHeight());
        assertFalse(image.getColorModel().hasAlpha(), "JPG 不该带透明通道");

        int rgb = image.getRGB(10, 10);
        assertColor((198 << 16) | (74 << 8) | 52, rgb, 12);
    }

    @Test
    @DisplayName("转 PNG：保留透明通道与 alpha 值")
    void convertsToPngKeepingAlpha(@TempDir Path dir) throws Exception {
        Path source = copy(ALPHA, dir, "alpha.avif");
        Path target = dir.resolve("alpha.png");

        AvifConverter.convert(source, target, AvifConverter.Target.PNG);

        BufferedImage image = ImageIO.read(target.toFile());
        assertEquals(32, image.getWidth());
        assertEquals(24, image.getHeight());
        assertTrue(image.getColorModel().hasAlpha(), "PNG 应保留透明通道");

        int alpha = (image.getRGB(5, 5) >>> 24) & 0xFF;
        assertEquals(128, alpha, 8, "源图 alpha 为 128，转换后应基本一致");
    }

    @Test
    @DisplayName("带透明的图转 JPG 时铺白底，不会变成黑块")
    void flattensAlphaOnWhite(@TempDir Path dir) throws Exception {
        Path source = copy(ALPHA, dir, "alpha.avif");
        Path target = dir.resolve("alpha.jpg");

        AvifConverter.convert(source, target, AvifConverter.Target.JPG);

        BufferedImage image = ImageIO.read(target.toFile());
        int rgb = image.getRGB(5, 5);
        // 半透明蓝叠在白底上应偏浅，关键是三个通道都不该接近 0（黑）
        assertTrue(((rgb >> 16) & 0xFF) > 120, "R 通道不该是黑：" + Integer.toHexString(rgb));
        assertTrue(((rgb >> 8) & 0xFF) > 150, "G 通道不该是黑：" + Integer.toHexString(rgb));
        assertTrue((rgb & 0xFF) > 180, "B 通道不该是黑：" + Integer.toHexString(rgb));
    }

    @Test
    @DisplayName("不是 AVIF 的文件给出可读的失败原因")
    void rejectsNonAvif(@TempDir Path dir) throws Exception {
        Path fake = dir.resolve("假的.avif");
        Files.writeString(fake, "not an image at all");

        ConversionException error = assertThrows(ConversionException.class,
                () -> AvifConverter.convert(fake, dir.resolve("假的.jpg"), AvifConverter.Target.JPG));
        assertTrue(error.getMessage().contains("AVIF"), error.getMessage());
    }

    @Test
    @DisplayName("文件不存在时不会抛底层异常")
    void missingFile(@TempDir Path dir) {
        ConversionException error = assertThrows(ConversionException.class,
                () -> AvifConverter.convert(dir.resolve("没有.avif"), dir.resolve("没有.jpg"),
                        AvifConverter.Target.JPG));
        assertTrue(error.getMessage().contains("不存在"), error.getMessage());
    }

    /** 把测试资源复制到临时目录，转换只写临时目录，不污染 resources。 */
    private static Path copy(String resource, Path dir, String name) throws Exception {
        Path target = dir.resolve(name);
        try (InputStream in = AvifConverterTest.class.getResourceAsStream(resource)) {
            assertTrue(in != null, "缺少测试资源：" + resource);
            Files.copy(in, target);
        }
        return target;
    }

    /** 逐个通道比对，容忍 JPEG 的量化误差。 */
    private static void assertColor(int expected, int actual, int tolerance) {
        for (int shift : new int[]{16, 8, 0}) {
            int want = (expected >> shift) & 0xFF;
            int got = (actual >> shift) & 0xFF;
            assertTrue(Math.abs(want - got) <= tolerance,
                    "通道不一致：期望 " + want + "，实际 " + got);
        }
    }
}
