package com.daliwan.tool.core.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvCommandTest {

    @Test
    @DisplayName("两个开关都能被识别")
    void matchesBothFlags() {
        assertTrue(CsvCommand.matches(new String[]{"--csv-to-xlsx", "a.csv"}));
        assertTrue(CsvCommand.matches(new String[]{"--csv-to-pdf", "a.csv"}));
        assertFalse(CsvCommand.matches(new String[]{"--to-pdf", "a.csv"}));
        assertFalse(CsvCommand.matches((String[]) null));
    }

    @Test
    @DisplayName("flagOf 返回第一个 CSV 开关")
    void returnsFirstFlag() {
        assertEquals("--csv-to-pdf", CsvCommand.flagOf(new String[]{"x", "--csv-to-pdf"}));
        assertEquals("--csv-to-xlsx", CsvCommand.flagOf(new String[]{"--csv-to-xlsx"}));
        assertTrue(CsvCommand.flagOf(new String[]{"--to-pdf"}) == null);
    }

    @Test
    @DisplayName("输出路径：同目录同名换扩展名，重名不覆盖")
    void derivesTargetPath(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("员工.csv");
        Files.writeString(source, "a\n");
        assertEquals(dir.resolve("员工.xlsx"), CsvCommand.targetOf(source, CsvCommand.XLSX_FLAG));
        assertEquals(dir.resolve("员工.pdf"), CsvCommand.targetOf(source, CsvCommand.PDF_FLAG));

        // 已有同名目标时自动加序号
        Files.writeString(dir.resolve("员工.xlsx"), "占用");
        Path target = CsvCommand.targetOf(source, CsvCommand.XLSX_FLAG);
        assertEquals("员工(1).xlsx", target.getFileName().toString());
    }

    @Test
    @DisplayName("没有扩展名或大写扩展名都不影响命名")
    void handlesOddNames(@TempDir Path dir) {
        assertEquals(dir.resolve("README.xlsx"),
                CsvCommand.targetOf(dir.resolve("README"), CsvCommand.XLSX_FLAG));
        assertEquals(dir.resolve("名单.xlsx"),
                CsvCommand.targetOf(dir.resolve("名单.CSV"), CsvCommand.XLSX_FLAG));
    }
}
