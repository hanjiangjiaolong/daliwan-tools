package com.daliwan.tool.core.doc;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XlsxRebuilderTest {

    private static final String BODY = "ALPHA BETA GAMMA DELTA";

    @TempDir
    Path dir;

    @Test
    void removesRepeatedWatermarkAndKeepsBodyText() throws Exception {
        Path pdf = sample(dir.resolve("watermark.pdf"), true);
        Path out = dir.resolve("watermark.xlsx");

        XlsxRebuilder.Outcome outcome = XlsxRebuilder.convert(pdf, out, XlsxRebuilder.Settings.defaults());

        assertTrue(outcome.filtered(), "应当识别出水印");
        assertTrue(outcome.watermarkSizes().contains(50f), "水印字号应为 50pt");
        List<String> cells = texts(out);
        assertTrue(cells.stream().noneMatch(text -> text.contains("X")), "水印字不应残留：" + cells);
        assertTrue(cells.stream().anyMatch(text -> text.contains("ALPHA")), "正文应保留：" + cells);
    }

    @Test
    void leavesCleanDocumentAlone() throws Exception {
        Path pdf = sample(dir.resolve("clean.pdf"), false);
        Path out = dir.resolve("clean.xlsx");

        XlsxRebuilder.Outcome outcome = XlsxRebuilder.convert(pdf, out, XlsxRebuilder.Settings.defaults());

        assertFalse(outcome.filtered(), "干净文档不该被判定为有水印");
        List<String> cells = texts(out);
        assertTrue(cells.stream().anyMatch(text -> text.contains("ALPHA")), "正文应保留：" + cells);
    }

    /**
     * 造一份样本：正文八行 "ALPHA BETA GAMMA DELTA"，
     * 可选地叠上 240 个 50pt 的 "X" 当水印（一种字符反复出现，去重比率 1/240）。
     */
    private static Path sample(Path pdf, boolean withWatermark) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(new PDRectangle(600, 800));
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                if (withWatermark) {
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 50);
                    for (int row = 0; row < 12; row++) {
                        cs.beginText();
                        cs.newLineAtOffset(15, 760 - row * 40);
                        cs.showText("X".repeat(20));
                        cs.endText();
                    }
                }
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 8);
                for (int line = 0; line < 20; line++) {
                    cs.beginText();
                    cs.newLineAtOffset(20, 300 - line * 12);
                    cs.showText(BODY);
                    cs.endText();
                }
            }
            doc.save(pdf.toFile());
        }
        return pdf;
    }

    private static List<String> texts(Path xlsx) throws IOException {
        List<String> out = new ArrayList<>();
        try (InputStream in = Files.newInputStream(xlsx);
             Workbook wb = new XSSFWorkbook(in)) {
            for (Sheet sheet : wb) {
                for (Row row : sheet) {
                    for (Cell cell : row) {
                        String text = cell.toString();
                        if (!text.isBlank()) {
                            out.add(text);
                        }
                    }
                }
            }
        }
        return out;
    }
}
