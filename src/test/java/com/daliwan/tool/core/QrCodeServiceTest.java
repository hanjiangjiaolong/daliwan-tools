package com.daliwan.tool.core;

import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QrCodeServiceTest {

    /** 回归样本：真实发票截图里识别出的内容。 */
    private static final String INVOICE =
            "01,32,,25332000000261528283,160000.00,20250620,,F07A";

    private String roundTrip(String text, QrCodeService.Level level) throws Exception {
        BitMatrix matrix = QrCodeService.encode(text, 300, level, 2);
        BufferedImage image = MatrixToImageWriter.toBufferedImage(matrix);
        return QrCodeService.decode(image);
    }

    @Test
    @DisplayName("生成的点阵是正方形且边长接近请求值")
    void encodesSquareMatrix() throws Exception {
        BitMatrix matrix = QrCodeService.encode("https://example.com", 400, QrCodeService.Level.MEDIUM, 2);
        assertEquals(matrix.getWidth(), matrix.getHeight());
        assertTrue(matrix.getWidth() >= 200, "实际边长：" + matrix.getWidth());
        assertTrue(matrix.getWidth() <= 400);
    }

    @Test
    @DisplayName("英文内容往返一致")
    void roundTripsAscii() throws Exception {
        String text = "https://example.com/path?query=1&lang=zh";
        assertEquals(text, roundTrip(text, QrCodeService.Level.MEDIUM));
    }

    @Test
    @DisplayName("中文内容按 UTF-8 往返一致")
    void roundTripsChinese() throws Exception {
        String text = "开发者工具箱：二维码生成与识别";
        assertEquals(text, roundTrip(text, QrCodeService.Level.MEDIUM));
    }

    @Test
    @DisplayName("高容错级别同样可还原")
    void roundTripsWithHighCorrection() throws Exception {
        String text = "容错级别 H 测试";
        assertEquals(text, roundTrip(text, QrCodeService.Level.HIGH));
    }

    @Test
    @DisplayName("多行文本往返一致")
    void roundTripsMultiline() throws Exception {
        String text = "第一行\n第二行\n第三行";
        assertEquals(text, roundTrip(text, QrCodeService.Level.QUARTILE));
    }

    @Test
    @DisplayName("空内容被拒绝")
    void rejectsEmptyText() {
        assertThrows(QrCodeException.class,
                () -> QrCodeService.encode("", 300, QrCodeService.Level.MEDIUM, 2));
        assertThrows(QrCodeException.class,
                () -> QrCodeService.encode(null, 300, QrCodeService.Level.MEDIUM, 2));
    }

    @Test
    @DisplayName("超出容量的内容给出提示")
    void rejectsOversizedText() {
        String text = "x".repeat(5000);
        QrCodeException error = assertThrows(QrCodeException.class,
                () -> QrCodeService.encode(text, 300, QrCodeService.Level.HIGH, 2));
        assertTrue(error.getMessage().contains("容量"));
    }

    @Test
    @DisplayName("空白图片识别失败并给出可读提示")
    void decodeFailsOnBlankImage() {
        BufferedImage blank = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        QrCodeException error = assertThrows(QrCodeException.class, () -> QrCodeService.decode(blank));
        assertTrue(error.getMessage().contains("未在图片中识别到二维码"));
    }

    @Test
    @DisplayName("带透明通道的 PNG 也能识别")
    void decodesImageWithAlpha() throws Exception {
        BitMatrix matrix = QrCodeService.encode("透明背景测试", 300, QrCodeService.Level.MEDIUM, 2);
        BufferedImage source = MatrixToImageWriter.toBufferedImage(matrix);
        BufferedImage withAlpha = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        withAlpha.getGraphics().drawImage(source, 0, 0, null);

        assertEquals("透明背景测试", QrCodeService.decode(withAlpha));
    }

    // ------------------------------------------------------------ 识别鲁棒性

    @Test
    @DisplayName("真实发票截图里的小二维码能识别")
    void decodesRealScreenshot() throws Exception {
        assertEquals(INVOICE, QrCodeService.decode(resource("qr-invoice-screenshot.png")));
    }

    @Test
    @DisplayName("被软件放大 11 倍插值糊掉的截图仍能救回")
    void decodesBlurredUpscaledScreenshot() throws Exception {
        // 这张是 JavaFX Image 把 165×181 拉到 1823×2000 后的真实产物。
        // 旧的「单次 HybridBinarizer」在这里必然失败，靠全局直方图兜回来。
        assertEquals(INVOICE, QrCodeService.decode(resource("qr-blurred-screenshot.png")));
    }

    @Test
    @DisplayName("反色（浅码深底）二维码能识别")
    void decodesInvertedQrCode() throws Exception {
        BufferedImage source = MatrixToImageWriter.toBufferedImage(
                QrCodeService.encode("反色二维码", 300, QrCodeService.Level.MEDIUM, 2));
        BufferedImage inverted = new BufferedImage(
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                int v = 255 - (source.getRGB(x, y) & 0xFF);
                inverted.setRGB(x, y, (v << 16) | (v << 8) | v);
            }
        }
        assertEquals("反色二维码", QrCodeService.decode(inverted));
    }

    @Test
    @DisplayName("超大图片等比压缩后仍能识别")
    void decodesOversizedImage() throws Exception {
        BufferedImage qr = MatrixToImageWriter.toBufferedImage(
                QrCodeService.encode("大图识别", 300, QrCodeService.Level.MEDIUM, 2));
        BufferedImage big = new BufferedImage(2600, 2400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = big.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, big.getWidth(), big.getHeight());
        g.drawImage(qr, 120, 120, null);
        g.dispose();

        assertEquals("大图识别", QrCodeService.decode(big));
    }

    @Test
    @DisplayName("小图放大用最近邻，边缘不被插值糊掉")
    void decodesTinyQrCode() throws Exception {
        BufferedImage qr = MatrixToImageWriter.toBufferedImage(
                QrCodeService.encode("https://example.com/tiny", 300, QrCodeService.Level.MEDIUM, 2));
        BufferedImage tiny = new BufferedImage(90, 90, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = tiny.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 90, 90);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(qr, 0, 0, 90, 90, null);
        g.dispose();

        assertEquals("https://example.com/tiny", QrCodeService.decode(tiny));
    }

    private static BufferedImage resource(String name) throws IOException {
        try (InputStream in = QrCodeServiceTest.class.getResourceAsStream("/" + name)) {
            assertNotNull(in, "测试资源缺失：" + name);
            return ImageIO.read(in);
        }
    }
}
