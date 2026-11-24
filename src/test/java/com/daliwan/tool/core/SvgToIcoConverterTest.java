package com.daliwan.tool.core;

import com.daliwan.tool.core.doc.ConversionException;
import com.daliwan.tool.util.IcoEncoderTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SvgToIcoConverterTest {

    /** 圆角方块 + 白圆：四角透明、中心纯白、上边中点纯蓝。 */
    private static final String ICON_SVG =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 64 64\" width=\"64\" height=\"64\">"
                    + "<rect x=\"2\" y=\"2\" width=\"60\" height=\"60\" rx=\"14\" fill=\"#2d7ff9\"/>"
                    + "<circle cx=\"32\" cy=\"32\" r=\"20\" fill=\"#ffffff\"/>"
                    + "</svg>";

    /** 长方形：验证等比居中而不是拉伸。 */
    private static final String WIDE_SVG =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 100\">"
                    + "<rect x=\"0\" y=\"0\" width=\"200\" height=\"100\" fill=\"#e74c3c\"/>"
                    + "<circle cx=\"100\" cy=\"50\" r=\"40\" fill=\"#f1c40f\"/>"
                    + "</svg>";

    @Test
    @DisplayName("一份 SVG 产出含七档尺寸的 ICO，每张都能解码")
    void producesAllIconSizes(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("app.svg");
        Files.writeString(source, ICON_SVG, StandardCharsets.UTF_8);
        Path target = dir.resolve("app.ico");

        SvgToIcoConverter.convert(source, target);

        assertTrue(Files.size(target) > 1000, "七张 PNG 不该是空壳");
        List<BufferedImage> images = readIco(Files.readAllBytes(target));
        assertEquals(SvgToIcoConverter.SIZES.length, images.size());
        for (int i = 0; i < SvgToIcoConverter.SIZES.length; i++) {
            int expected = SvgToIcoConverter.SIZES[i];
            assertEquals(expected, images.get(i).getWidth(), "第 " + i + " 张宽度");
            assertEquals(expected, images.get(i).getHeight(), "第 " + i + " 张高度");
        }
    }

    @Test
    @DisplayName("圆角外的四角保持透明，中心白圆、上边蓝底都渲染出来")
    void rendersTransparencyAndColors(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("app.svg");
        Files.writeString(source, ICON_SVG, StandardCharsets.UTF_8);
        Path target = dir.resolve("app.ico");
        SvgToIcoConverter.convert(source, target);

        BufferedImage big = readIco(Files.readAllBytes(target)).get(6); // 256×256
        assertEquals(0, (big.getRGB(0, 0) >>> 24) & 0xFF, "左上角透明");
        assertEquals(0, (big.getRGB(255, 0) >>> 24) & 0xFF, "右上角透明");
        assertEquals(0xFFFFFFFF, big.getRGB(128, 128), "中心是白色圆");
        assertEquals(0xFF2D7FF9, big.getRGB(128, 20), "上方是蓝色底（避开圆角边缘）");
    }

    @Test
    @DisplayName("长方形 SVG 等比居中，不被拉成正方形")
    void keepsAspectRatio(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("wide.svg");
        Files.writeString(source, WIDE_SVG, StandardCharsets.UTF_8);
        Path target = dir.resolve("wide.ico");
        SvgToIcoConverter.convert(source, target);

        BufferedImage image = readIco(Files.readAllBytes(target)).get(4); // 64×64
        assertEquals(0, (image.getRGB(0, 0) >>> 24) & 0xFF, "上下应留透明边：左上角透明");
        assertEquals(0, (image.getRGB(32, 2) >>> 24) & 0xFF, "顶部中间也透明");
        assertEquals(0xFFE74C3C, image.getRGB(2, 32), "中间偏左是红色矩形");
        assertEquals(0xFFF1C40F, image.getRGB(32, 32), "正中是黄色圆");
        // 等比后内容占 64×32、垂直居中，即 y=16..47；若被拉伸则第 0 行也会是红的
        assertEquals(64, image.getHeight());
    }

    @Test
    @DisplayName(".svgz（gzip 压缩）与普通 .svg 产出同样的图")
    void acceptsGzippedSvg(@TempDir Path dir) throws Exception {
        Path plain = dir.resolve("a.svg");
        Files.writeString(plain, ICON_SVG, StandardCharsets.UTF_8);
        Path gzipped = dir.resolve("a.svgz");
        try (GZIPOutputStream gzip = new GZIPOutputStream(Files.newOutputStream(gzipped))) {
            gzip.write(ICON_SVG.getBytes(StandardCharsets.UTF_8));
        }

        Path plainIco = dir.resolve("plain.ico");
        Path gzipIco = dir.resolve("gzip.ico");
        SvgToIcoConverter.convert(plain, plainIco);
        SvgToIcoConverter.convert(gzipped, gzipIco);

        assertArrayEquals(Files.readAllBytes(plainIco), Files.readAllBytes(gzipIco),
                "同一份内容，压缩与否应该逐字节一致");
    }

    @Test
    @DisplayName("内容其实是 gzip 但扩展名写成 .svg 也能认")
    void detectsGzipMagic(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("mislabeled.svg");
        try (GZIPOutputStream gzip = new GZIPOutputStream(Files.newOutputStream(source))) {
            gzip.write(ICON_SVG.getBytes(StandardCharsets.UTF_8));
        }
        Path target = dir.resolve("mislabeled.ico");
        SvgToIcoConverter.convert(source, target);
        assertEquals(7, readIco(Files.readAllBytes(target)).size());
    }

    @Test
    @DisplayName("格式能力清单与菜单保持一致")
    void capabilityHelpers() {
        assertEquals("--svg-to-ico", SvgToIcoConverter.FLAG);
        assertEquals(".ico", SvgToIcoConverter.EXTENSION);
        assertEquals(List.of(".svg", ".svgz"), SvgToIcoConverter.extensions());
        assertEquals(".svg / .svgz", SvgToIcoConverter.supportedExtensions());
        assertEquals("16 / 24 / 32 / 48 / 64 / 128 / 256", SvgToIcoConverter.sizesSummary());
        assertTrue(SvgToIcoConverter.isSupported("LOGO.SVG"));
        assertTrue(SvgToIcoConverter.isSupported("logo.svgz"));
        assertFalse(SvgToIcoConverter.isSupported("logo.png"));
        assertFalse(SvgToIcoConverter.isSupported((String) null));
        assertFalse(SvgToIcoConverter.isSupported((Path) null));
    }

    @Test
    @DisplayName("不是 SVG 或文件不存在时给出能看懂的提示")
    void reportsBadInput(@TempDir Path dir) throws Exception {
        Path missing = dir.resolve("nope.svg");
        ConversionException absent = assertThrows(ConversionException.class,
                () -> SvgToIcoConverter.convert(missing, dir.resolve("x.ico")));
        assertTrue(absent.getMessage().contains("文件不存在"));

        Path wrongType = dir.resolve("a.png");
        Files.writeString(wrongType, "其实是个文本文件", StandardCharsets.UTF_8);
        ConversionException type = assertThrows(ConversionException.class,
                () -> SvgToIcoConverter.convert(wrongType, dir.resolve("x.ico")));
        assertTrue(type.getMessage().contains("只支持"));

        Path broken = dir.resolve("broken.svg");
        Files.writeString(broken, "这不是 SVG，就是一段文字", StandardCharsets.UTF_8);
        assertThrows(ConversionException.class,
                () -> SvgToIcoConverter.convert(broken, dir.resolve("x.ico")));
    }

    /** 按 ICO 目录把内嵌 PNG 全部解码出来（用 ImageIO 走真实解码路径）。 */
    private static List<BufferedImage> readIco(byte[] ico) throws IOException {
        List<byte[]> payloads = IcoEncoderTest.extract(ico);
        List<BufferedImage> images = new ArrayList<>(payloads.size());
        for (byte[] payload : payloads) {
            images.add(ImageIO.read(new ByteArrayInputStream(payload)));
        }
        return images;
    }
}
