package com.daliwan.tool.core.doc;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfCompressConverterTest {

    /** 造一份「一整页就是一张大图」的 PDF，模拟扫描件。 */
    private Path scannedPdf(Path dir, String name, int width, int height) throws Exception {
        return scannedPdf(dir, name, width, height, false);
    }

    /** {@code protectedPdf} 为 true 时加一道只限制权限、不设打开密码的保护。 */
    private Path scannedPdf(Path dir, String name, int width, int height, boolean protectedPdf)
            throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(42);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                // 随机噪点：无损压缩压不动，重编码成 JPEG 才会明显变小
                image.setRGB(x, y, random.nextInt(0xFFFFFF));
            }
        }
        Path file = dir.resolve(name);
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            PDImageXObject pdImage = LosslessFactory.createFromImage(document, image);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.drawImage(pdImage, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
            }
            if (protectedPdf) {
                StandardProtectionPolicy policy = new StandardProtectionPolicy(
                        "owner-password", "", new AccessPermission());
                document.protect(policy);
            }
            document.save(file.toFile());
        }
        return file;
    }

    @Test
    @DisplayName("扫描件压缩后变小，页数与页面尺寸不变")
    void shrinksScannedPdf(@TempDir Path dir) throws Exception {
        Path source = scannedPdf(dir, "扫描件.pdf", 2000, 2800);
        long originalBytes = Files.size(source);

        PdfCompressConverter.Result result = PdfCompressConverter.compress(
                source, PdfCompressConverter.Level.NORMAL);

        assertTrue(result.compressed(), "带大图的 PDF 应该能压小");
        assertNotNull(result.output());
        assertTrue(Files.isRegularFile(result.output()));
        assertTrue(Files.size(result.output()) < originalBytes);
        assertEquals("扫描件-压缩.pdf", result.output().getFileName().toString());
        assertEquals(1, result.images());

        try (PDDocument document = Loader.loadPDF(result.output().toFile())) {
            assertEquals(1, document.getNumberOfPages());
            assertEquals(PDRectangle.A4.getWidth(),
                    document.getPage(0).getMediaBox().getWidth(), 0.01f);
            PDResources resources = document.getPage(0).getResources();
            for (COSName name : resources.getXObjectNames()) {
                PDImageXObject image = (PDImageXObject) resources.getXObject(name);
                assertTrue(Math.max(image.getWidth(), image.getHeight()) <= 1600,
                        "图片最长边应缩到档位上限，实际 " + image.getWidth() + "×" + image.getHeight());
                assertEquals("jpg", image.getSuffix(), "重编码后的图应是 JPEG");
            }
        }
    }

    @Test
    @DisplayName("只设权限密码、能直接打开的 PDF：去掉加密后照常压缩")
    void compressesPermissionProtectedPdf(@TempDir Path dir) throws Exception {
        Path source = scannedPdf(dir, "加密扫描件.pdf", 1600, 2200, true);
        long originalBytes = Files.size(source);

        PdfCompressConverter.Result result = PdfCompressConverter.compress(
                source, PdfCompressConverter.Level.NORMAL);

        assertTrue(result.compressed(), "能直接打开的加密 PDF 也应能压小");
        assertTrue(Files.size(result.output()) < originalBytes);
        assertTrue(result.images() >= 1);
        // 输出不再带权限限制，任何阅读器都能直接打开
        try (PDDocument document = Loader.loadPDF(result.output().toFile())) {
            assertFalse(document.isEncrypted());
            assertEquals(1, document.getNumberOfPages());
        }
    }

    @Test
    void skipsPdfWithoutImages(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("纯文字.pdf");
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(PDRectangle.A4));
            document.save(source.toFile());
        }

        PdfCompressConverter.Result result = PdfCompressConverter.compress(source);

        assertFalse(result.compressed());
        assertNull(result.output());
        assertEquals(0, result.images());
        assertFalse(Files.exists(dir.resolve("纯文字-压缩.pdf")), "压不动时不该留下文件");
    }

    @Test
    @DisplayName("小图标不必重编码")
    void leavesTinyImagesAlone(@TempDir Path dir) throws Exception {
        Path source = scannedPdf(dir, "小图.pdf", 40, 40);

        PdfCompressConverter.Result result = PdfCompressConverter.compress(source);

        assertFalse(result.compressed());
        assertEquals(0, result.images());
    }

    @Test
    @DisplayName("不是 PDF 的文件给出可读提示")
    void rejectsNonPdf(@TempDir Path dir) throws Exception {
        Path text = dir.resolve("note.txt");
        Files.writeString(text, "x");

        ConversionException error = assertThrows(ConversionException.class,
                () -> PdfCompressConverter.compress(text));
        assertTrue(error.getMessage().contains("不是 PDF"));
    }

    @Test
    @DisplayName("不存在的文件同样有提示")
    void rejectsMissingFile(@TempDir Path dir) {
        ConversionException error = assertThrows(ConversionException.class,
                () -> PdfCompressConverter.compress(dir.resolve("missing.pdf")));
        assertTrue(error.getMessage().contains("不存在"));
    }

    @Test
    @DisplayName("档位解析大小写不敏感，认不出回落到标准")
    void parsesLevels() {
        assertEquals(PdfCompressConverter.Level.SMALL,
                PdfCompressConverter.Level.parse(" SMALL "));
        assertEquals(PdfCompressConverter.Level.NORMAL,
                PdfCompressConverter.Level.parse("超大"));
        assertEquals(PdfCompressConverter.Level.NORMAL,
                PdfCompressConverter.Level.parse(null));
    }
}
