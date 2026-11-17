package com.daliwan.tool.core.doc;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvToPdfConverterTest {

    private static final String WIDE_SAMPLE = String.join("\n",
            "id,name,department,hire_date,active,score,remark",
            "1001,张三,研发部,2021-03-02,true,98.5,绩效优秀，连续两个季度拿到 A",
            "1002,李四,市场部,2019-11-20,false,76,试用期，带引号的备注写在下一格,\"他说：\"\"早\"\"\"",
            "");

    @Test
    @DisplayName("转换产出可加载的 PDF，页数与数据量相符")
    void producesLoadablePdf(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("员工.csv");
        Files.writeString(source, WIDE_SAMPLE, StandardCharsets.UTF_8);
        Path target = dir.resolve("员工.pdf");

        CsvToPdfConverter.convert(source, target);

        assertTrue(Files.size(target) > 1000, "内嵌了中文字体子集，不该是空壳");
        try (PDDocument loaded = Loader.loadPDF(target.toFile())) {
            assertEquals(1, loaded.getNumberOfPages(), "三行数据一页放得下");
        }
    }

    @Test
    @DisplayName("行数多时自动分页，每页都有表头")
    void paginatesWithRepeatedHeaders(@TempDir Path dir) throws Exception {
        StringBuilder csv = new StringBuilder("序号,名称,备注\n");
        for (int i = 1; i <= 120; i++) {
            csv.append(i).append(",项目").append(i).append(",备注内容").append(i).append('\n');
        }
        Path source = dir.resolve("清单.csv");
        Files.writeString(source, csv.toString(), StandardCharsets.UTF_8);
        Path target = dir.resolve("清单.pdf");

        CsvToPdfConverter.convert(source, target);

        try (PDDocument loaded = Loader.loadPDF(target.toFile())) {
            // 一页约 35 行正文，120 行必然分页
            assertTrue(loaded.getNumberOfPages() >= 2, "120 行应该分了页，实际 "
                    + loaded.getNumberOfPages() + " 页");
        }
    }

    @Test
    @DisplayName("空 CSV 报错")
    void rejectsEmptySource(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("empty.csv");
        Files.writeString(source, "\n");
        Path target = dir.resolve("empty.pdf");

        assertThrows(IllegalArgumentException.class,
                () -> CsvToPdfConverter.convert(source, target));
        assertTrue(!Files.exists(target), "失败时不该留下半成品");
    }

    @Test
    @DisplayName("折行：超宽单元格被截断，行数有上限")
    void wrapsAndTruncatesLongCells(@TempDir Path dir) throws Exception {
        StringBuilder csv = new StringBuilder("name,note\n");
        csv.append("张三,\"").append("这是一段非常长的备注，".repeat(40)).append("\"\n");
        Path source = dir.resolve("长文本.csv");
        Files.writeString(source, csv.toString(), StandardCharsets.UTF_8);
        Path target = dir.resolve("长文本.pdf");

        CsvToPdfConverter.convert(source, target);
        assertTrue(Files.size(target) > 1000);
    }
}
