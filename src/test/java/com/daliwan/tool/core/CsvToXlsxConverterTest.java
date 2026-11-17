package com.daliwan.tool.core;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvToXlsxConverterTest {

    private static final String SAMPLE = "name,score,id\n张三,98.5,1234567890123456789\n李四,76,1002\n";

    @Test
    @DisplayName("转换结果可被 Excel 打开：表头、数值、长编号各就各位")
    void convertsToReadableWorkbook(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("员工.csv");
        Files.writeString(source, SAMPLE, StandardCharsets.UTF_8);
        Path target = dir.resolve("员工.xlsx");

        CsvToXlsxConverter.convert(source, target);

        assertTrue(Files.size(target) > 0);
        try (InputStream in = Files.newInputStream(target);
             XSSFWorkbook workbook = new XSSFWorkbook(in)) {
            Sheet sheet = workbook.getSheetAt(0);
            // 工作表名取自源文件名
            assertEquals("员工", workbook.getSheetName(0));

            Row header = sheet.getRow(0);
            assertEquals("name", header.getCell(0).getStringCellValue());
            assertEquals("score", header.getCell(1).getStringCellValue());

            Row first = sheet.getRow(1);
            assertEquals("张三", first.getCell(0).getStringCellValue());
            // 98.5 能当数字，写成数值单元格
            assertEquals(CellType.NUMERIC, first.getCell(1).getCellType());
            assertEquals(98.5, first.getCell(1).getNumericCellValue(), 1e-9);
            // 19 位编号超精度上限，留文本不被吃成 0000
            assertEquals(CellType.STRING, first.getCell(2).getCellType());
            assertEquals("1234567890123456789", first.getCell(2).getStringCellValue());

            Row second = sheet.getRow(2);
            assertEquals(CellType.NUMERIC, second.getCell(2).getCellType());
            assertEquals(1002, second.getCell(2).getNumericCellValue(), 1e-9);
        }
    }

    @Test
    @DisplayName("GBK 编码的 CSV 一样能转")
    void convertsGbkSource(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("名单.csv");
        Files.write(source, "姓名,部门\n张三,研发部\n".getBytes("GBK"));
        Path target = dir.resolve("名单.xlsx");

        CsvToXlsxConverter.convert(source, target);

        try (InputStream in = Files.newInputStream(target);
             XSSFWorkbook workbook = new XSSFWorkbook(in)) {
            Sheet sheet = workbook.getSheetAt(0);
            assertEquals("张三", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("研发部", sheet.getRow(1).getCell(1).getStringCellValue());
        }
    }

    @Test
    @DisplayName("空 CSV 报错而不是产出空表")
    void rejectsEmptySource(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("empty.csv");
        Files.writeString(source, "\n");
        Path target = dir.resolve("empty.xlsx");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> CsvToXlsxConverter.convert(source, target));
        assertTrue(error.getMessage().contains("空"));
    }

    @Test
    @DisplayName("工作表名取源文件名，带扩展名也照常剥掉")
    void derivesSheetName() {
        assertEquals("员工名单", CsvToXlsxConverter.sheetName(Path.of("D:/导出/员工名单.csv")));
        assertEquals("readme", CsvToXlsxConverter.sheetName(Path.of("readme.CSV")));
        assertEquals(".hidden", CsvToXlsxConverter.sheetName(Path.of(".hidden")));
    }
}
