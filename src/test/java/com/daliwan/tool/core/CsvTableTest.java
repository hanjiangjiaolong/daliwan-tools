package com.daliwan.tool.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CsvTableTest {

    @Test
    @DisplayName("基础解析：表头 + 数据行")
    void parsesPlainRows() {
        CsvTable.Table table = CsvTable.parse("name,age\n张三,25\n李四,30\n");
        assertEquals(List.of("name", "age"), table.columns());
        assertEquals(2, table.rows().size());
        assertEquals(List.of("李四", "30"), table.rows().get(1));
    }

    @Test
    @DisplayName("引号字段里可以有逗号、转义引号与换行")
    void parsesQuotedFields() {
        CsvTable.Table table = CsvTable.parse("name,note\n张三,\"他说：\"\"早\"\", 迟到\"\n");
        assertEquals(List.of("张三", "他说：\"早\", 迟到"), table.rows().get(0));
    }

    @Test
    @DisplayName("引号字段里的换行不拆行")
    void keepsNewlineInsideQuotes() {
        CsvTable.Table table = CsvTable.parse("name,note\n张三,\"第一行\n第二行\"\n李四,\n");
        assertEquals("第一行\n第二行", table.rows().get(0).get(1));
        assertEquals(2, table.rows().size());
    }

    @Test
    @DisplayName("内容中间的裸引号按普通字符处理")
    void toleratesBareQuotes() {
        CsvTable.Table table = CsvTable.parse("name\nabc\"def\n");
        assertEquals("abc\"def", table.rows().get(0).get(0));
    }

    @Test
    @DisplayName("CRLF / LF / CR 三种行分隔都认（同一份里混用也行）")
    void handlesAllLineSeparators() {
        assertEquals(3, CsvTable.parse("h1,h2\nr1,r2\r\nr3,r4\nr5,r6\r").rows().size());
    }

    @Test
    @DisplayName("列数不齐按最宽一行补齐空单元格")
    void padsRaggedRows() {
        CsvTable.Table table = CsvTable.parse("a,b,c\n1,2\n3,4,5,6\n");
        assertEquals(List.of("1", "2", "", ""), table.rows().get(0));
        assertEquals(4, table.columns().size());
        assertEquals(List.of("3", "4", "5", "6"), table.rows().get(1));
    }

    @Test
    @DisplayName("末尾的空行丢弃，中间的空行保留")
    void trimsTrailingBlankRowsOnly() {
        CsvTable.Table table = CsvTable.parse("a,b\n1,2\n\n\n3,4\n\n");
        assertEquals(2, table.rows().size());
        assertEquals(List.of("3", "4"), table.rows().get(1));
    }

    @Test
    @DisplayName("空内容返回 null，供调用方报「文件是空的」")
    void emptyTextYieldsNull() {
        assertNull(CsvTable.parse(""));
        assertNull(CsvTable.parse("\n\n"));
        assertNull(CsvTable.parse("  \n"));
    }

    @Test
    @DisplayName("行尾的逗号产生一个空的末列")
    void keepsTrailingEmptyField() {
        CsvTable.Table table = CsvTable.parse("a,b,c\n1,2,\n");
        assertEquals(List.of("1", "2", ""), table.rows().get(0));
    }

    @Test
    @DisplayName("编码探测：UTF-8 BOM、GBK、纯 ASCII")
    void detectsCharsets(@TempDir Path dir) throws Exception {
        assertEquals(StandardCharsets.UTF_8, CsvTable.detectCharset(
                "姓名\n张三".getBytes(StandardCharsets.UTF_8)));
        assertEquals(StandardCharsets.UTF_8, CsvTable.detectCharset(
                new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'a', ',', 'b'}));
        assertEquals(Charset.forName("GBK"), CsvTable.detectCharset(
                "姓名\n张三".getBytes("GBK")));
        assertEquals(StandardCharsets.UTF_8, CsvTable.detectCharset("a,b\n1,2".getBytes()));
    }

    @Test
    @DisplayName("GBK 编码的文件读出来是正确的中文")
    void readsGbkFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("gbk.csv");
        Files.write(file, "姓名,备注\n张三,长期出差\n".getBytes("GBK"));
        CsvTable.Table table = CsvTable.read(file);
        assertEquals(List.of("姓名", "备注"), table.columns());
        assertEquals("张三", table.rows().get(0).get(0));
    }

    @Test
    @DisplayName("UTF-8 BOM 文件读出来不带 BOM 字符")
    void stripsBomOnRead(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("bom.csv");
        Files.write(file, "\uFEFF姓名\n张三\n".getBytes(StandardCharsets.UTF_8));
        CsvTable.Table table = CsvTable.read(file);
        assertEquals("姓名", table.columns().get(0));
    }

    @Test
    @DisplayName("空文件解析返回 null")
    void emptyFileYieldsNull(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("empty.csv");
        Files.writeString(file, "\n");
        assertNull(CsvTable.read(file));
    }

    @Test
    @DisplayName("长数字与空单元格原样保留，交给导出器决定类型")
    void keepsLongNumbersAsText() {
        CsvTable.Table table = CsvTable.parse("id\n1234567890123456789\n");
        assertEquals("1234567890123456789", table.rows().get(0).get(0));
        assertThrows(NullPointerException.class, () -> CsvTable.parse(null));
    }
}
