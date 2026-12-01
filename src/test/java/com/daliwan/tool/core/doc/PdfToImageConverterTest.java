package com.daliwan.tool.core.doc;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PDF 转图片：一页一张 PNG，单页放同目录、多页收进文件夹。
 *
 * <p>断言用「PNG 文件头 + 像素尺寸」而不是比对图片内容：渲染结果的抗锯齿细节
 * 依赖 PDFBox 版本，比图会变成替 PDFBox 记快照。
 */
class PdfToImageConverterTest {

    /** 生成一份指定页数的 PDF，每页画一行字（纯空白页也能渲染，但有内容更像真实文件）。 */
    private Path createPdf(Path dir, String name, int pages) throws IOException {
        return createPdf(dir, name, pages, PDRectangle.A5);
    }

    private Path createPdf(Path dir, String name, int pages, PDRectangle pageSize) throws IOException {
        Path file = dir.resolve(name);
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                PDPage page = new PDPage(pageSize);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(40, 400);
                    content.showText("page " + (i + 1));
                    content.endText();
                }
            }
            document.save(file.toFile());
        }
        return file;
    }

    /** PNG 头部 + IHDR 里的宽高，用来确认「确实是张 PNG，而且尺寸对得上」。 */
    private int[] pngSize(Path file) throws IOException {
        byte[] head = new byte[24];
        try (var in = Files.newInputStream(file)) {
            assertEquals(24, in.read(head), "PNG 至少要有 24 字节头");
        }
        assertEquals((byte) 0x89, head[0]);
        assertEquals('P', head[1]);
        assertEquals('N', head[2]);
        assertEquals('G', head[3]);
        int width = ((head[16] & 0xFF) << 24) | ((head[17] & 0xFF) << 16)
                | ((head[18] & 0xFF) << 8) | (head[19] & 0xFF);
        int height = ((head[20] & 0xFF) << 24) | ((head[21] & 0xFF) << 16)
                | ((head[22] & 0xFF) << 8) | (head[23] & 0xFF);
        return new int[]{width, height};
    }

    @Test
    @DisplayName("单页：图片直接落在 PDF 同目录，文件名换扩展名")
    void singlePageGoesNextToThePdf(@TempDir Path dir) throws Exception {
        Path pdf = createPdf(dir, "合同.pdf", 1);

        PdfToImageConverter.Result result = PdfToImageConverter.convert(pdf);

        assertEquals(1, result.images().size());
        assertEquals(dir, result.directory(), "单页不该另建文件夹");
        assertEquals(dir.resolve("合同.png"), result.images().get(0));
        assertEquals(result.images().get(0), result.displayPath(), "单页展示那张图本身");
        assertTrue(Files.isRegularFile(result.images().get(0)));

        int[] size = pngSize(result.images().get(0));
        // A5 是 148×210 mm，150 DPI 下约 874×1240；只校验数量级，别锁死 PDFBox 的取整方式
        assertTrue(size[0] > 800 && size[0] < 950, "宽约 874，实际 " + size[0]);
        assertTrue(size[1] > 1180 && size[1] < 1300, "高约 1240，实际 " + size[1]);
    }

    @Test
    @DisplayName("多页：同目录建同名文件夹，一页一张、页码补零")
    void multiplePagesGoIntoAFolder(@TempDir Path dir) throws Exception {
        Path pdf = createPdf(dir, "报告.pdf", 3);

        PdfToImageConverter.Result result = PdfToImageConverter.convert(pdf);

        assertEquals(3, result.images().size());
        Path folder = dir.resolve("报告");
        assertEquals(folder, result.directory());
        assertTrue(Files.isDirectory(folder));
        assertEquals(folder, result.displayPath(), "多页展示文件夹");
        assertEquals(folder.resolve("报告-1.png"), result.images().get(0));
        assertEquals(folder.resolve("报告-2.png"), result.images().get(1));
        assertEquals(folder.resolve("报告-3.png"), result.images().get(2));
        for (Path image : result.images()) {
            assertTrue(Files.isRegularFile(image), "缺了 " + image);
            assertTrue(pngSize(image)[1] > 1000, "每页都该是 A5 的渲染尺寸");
        }
    }

    @Test
    @DisplayName("页数多到两位数时页码补零，资源管理器里排序才不会乱")
    void pageNumbersAreZeroPadded(@TempDir Path dir) throws Exception {
        Path pdf = createPdf(dir, "手册.pdf", 11);

        PdfToImageConverter.Result result = PdfToImageConverter.convert(pdf, 72);

        assertEquals(11, result.images().size());
        Path folder = dir.resolve("手册");
        assertEquals(folder.resolve("手册-01.png"), result.images().get(0));
        assertEquals(folder.resolve("手册-11.png"), result.images().get(10));
    }

    @Test
    @DisplayName("重名不覆盖：再转一次会另起文件夹或另起文件名")
    void neverOverwrites(@TempDir Path dir) throws Exception {
        Path onePage = createPdf(dir, "单页.pdf", 1);
        Path first = PdfToImageConverter.convert(onePage).images().get(0);
        Path second = PdfToImageConverter.convert(onePage).images().get(0);
        assertEquals(dir.resolve("单页.png"), first);
        assertEquals(dir.resolve("单页(1).png"), second, "第二次应当另起名字");
        assertTrue(Files.isRegularFile(first), "第一次的结果要留着");

        Path manyPages = createPdf(dir, "多页.pdf", 2);
        PdfToImageConverter.convert(manyPages);
        PdfToImageConverter.Result again = PdfToImageConverter.convert(manyPages);
        assertEquals(dir.resolve("多页(1)"), again.directory());
    }

    @Test
    @DisplayName("分辨率可调，像素尺寸按比例变化")
    void dpiScalesThePixels(@TempDir Path dir) throws Exception {
        Path pdf = createPdf(dir, "dpi.pdf", 1);

        int[] low = pngSize(PdfToImageConverter.convert(pdf, 72).images().get(0));
        Files.delete(dir.resolve("dpi.png"));
        int[] high = pngSize(PdfToImageConverter.convert(pdf, 150).images().get(0));

        assertTrue(low[0] < high[0], "150 DPI 应当比 72 DPI 宽");
        assertEquals(150.0 / 72, (double) high[0] / low[0], 0.1);
    }

    // ------------------------------------------------------------ 转长图

    @Test
    @DisplayName("转长图：多页纵向拼成一张，宽等于单页、高约等于各页之和")
    void longImageStacksPagesVertically(@TempDir Path dir) throws Exception {
        Path threePages = createPdf(dir, "合同.pdf", 3);
        Path singlePage = createPdf(dir, "单页.pdf", 1);

        int[] one = pngSize(PdfToImageConverter.convert(singlePage, 120).images().get(0));
        int[] stacked = pngSize(PdfToImageConverter.convertLong(threePages, 120).get(0));

        assertTrue(Math.abs(stacked[0] - one[0]) <= 3,
                "长图宽应等于单页宽，实际 " + stacked[0] + " vs " + one[0]);
        assertEquals(3.0, (double) stacked[1] / one[1], 0.05,
                "三页拼接后高度应约为单页的三倍");
    }

    @Test
    @DisplayName("转长图：十几页也能拼成一张，高度约等于各页之和")
    void longImageHandlesManyPages(@TempDir Path dir) throws Exception {
        Path many = createPdf(dir, "多页.pdf", 12);
        Path single = createPdf(dir, "一张.pdf", 1);

        int[] one = pngSize(PdfToImageConverter.convert(single, 120).images().get(0));
        int[] stacked = pngSize(PdfToImageConverter.convertLong(many, 120).get(0));

        assertTrue(Math.abs(stacked[0] - one[0]) <= 3, "长图宽应等于单页宽");
        assertEquals(12.0, (double) stacked[1] / one[1], 0.03,
                "十二页拼接后高度应约为单页的十二倍");
    }

    @Test
    @DisplayName("转长图：单页时就是这张图本身，落在 PDF 同目录")
    void longImageOfSinglePage(@TempDir Path dir) throws Exception {
        Path pdf = createPdf(dir, "单页.pdf", 1);
        Path longImage = PdfToImageConverter.convertLong(pdf, 120).get(0);

        assertEquals(dir.resolve("单页-长图.png"), longImage);
        assertTrue(Files.isRegularFile(longImage));

        int[] one = pngSize(PdfToImageConverter.convert(pdf, 120).images().get(0));
        int[] stacked = pngSize(longImage);
        assertTrue(Math.abs(stacked[0] - one[0]) <= 3);
        assertTrue(Math.abs(stacked[1] - one[1]) <= 3);
    }

    @Test
    @DisplayName("转长图：重名不覆盖，再转一次另起文件名")
    void longImageNeverOverwrites(@TempDir Path dir) throws Exception {
        Path pdf = createPdf(dir, "票据.pdf", 2);
        Path first = PdfToImageConverter.convertLong(pdf, 120).get(0);
        Path second = PdfToImageConverter.convertLong(pdf, 120).get(0);
        assertEquals(dir.resolve("票据-长图.png"), first);
        assertEquals(dir.resolve("票据-长图(1).png"), second);
        assertTrue(Files.isRegularFile(first), "第一次的结果要留着");
    }

    @Test
    @DisplayName("转长图：分辨率越高，长图越宽越高")
    void longImageDpiScales(@TempDir Path dir) throws Exception {
        Path pdf = createPdf(dir, "dpi.pdf", 2);
        int[] low = pngSize(PdfToImageConverter.convertLong(pdf, 72).get(0));
        Files.delete(dir.resolve("dpi-长图.png"));
        int[] high = pngSize(PdfToImageConverter.convertLong(pdf, 150).get(0));
        assertTrue(high[0] > low[0], "150 DPI 应比 72 DPI 宽");
        assertTrue(high[1] > low[1], "150 DPI 应比 72 DPI 高");
    }

    @Test
    @DisplayName("转长图：页数过多时自动切成多张，每张不超过高度上限")
    void longImageSplitsWhenTooManyPages(@TempDir Path dir) throws Exception {
        // 每页 300×3000pt，120 DPI 下 500×5000 像素：一张最多 12 页（60000 高），15 页正好两张
        Path pdf = createPdf(dir, "超长.pdf", 15, new PDRectangle(300, 3000));

        java.util.List<Path> parts = PdfToImageConverter.convertLong(pdf, 120);

        assertEquals(2, parts.size(), "15 页应切成两张");
        assertTrue(parts.get(0).getFileName().toString().endsWith("-长图-1.png"));
        assertTrue(parts.get(1).getFileName().toString().endsWith("-长图-2.png"));
        assertEquals(60000, pngSize(parts.get(0))[1], "第一张放满 12 页");
        assertEquals(15000, pngSize(parts.get(1))[1], "第二张剩 3 页");
    }

    @Test
    @DisplayName("转长图：不是 PDF、文件不存在都给出可读的提示")
    void longImageRejectsBadInput(@TempDir Path dir) throws Exception {
        Path txt = Files.writeString(dir.resolve("说明.txt"), "hello");
        assertEquals("不是 PDF 文件",
                assertThrows(ConversionException.class,
                        () -> PdfToImageConverter.convertLong(txt)).getMessage());
        assertEquals("文件不存在或已被移动",
                assertThrows(ConversionException.class,
                        () -> PdfToImageConverter.convertLong(dir.resolve("nope.pdf"))).getMessage());
    }

    @Test
    @DisplayName("不是 PDF、文件不存在、分辨率越界都给出可读的提示")
    void rejectsBadInput(@TempDir Path dir) throws Exception {
        Path txt = Files.writeString(dir.resolve("说明.txt"), "hello");
        assertEquals("不是 PDF 文件",
                assertThrows(ConversionException.class, () -> PdfToImageConverter.convert(txt)).getMessage());
        assertEquals("文件不存在或已被移动",
                assertThrows(ConversionException.class,
                        () -> PdfToImageConverter.convert(dir.resolve("nope.pdf"))).getMessage());

        Path pdf = createPdf(dir, "ok.pdf", 1);
        assertThrows(ConversionException.class, () -> PdfToImageConverter.convert(pdf, 10));
        assertThrows(ConversionException.class, () -> PdfToImageConverter.convert(pdf, 5000));
    }
}
