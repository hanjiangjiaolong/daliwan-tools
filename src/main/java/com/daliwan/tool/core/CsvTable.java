package com.daliwan.tool.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV 读取：RFC 4180 的解析规则 + 中文 CSV 最要紧的编码探测。
 *
 * <p>中文 CSV 两种来源：程序导出的 UTF-8（常带 BOM），与 Excel「另存为 CSV」
 * 的 ANSI（中文 Windows 上就是 GBK）。Excel 双击打开时按系统编码瞎猜，
 * 这里用更可靠的规则——
 * <ul>
 *   <li>有 BOM：按 BOM 说的算（UTF-8 / UTF-16LE / UTF-16BE）；</li>
 *   <li>无 BOM：先按 UTF-8 严格解码（非法序列立即报错），失败才退 GBK——
 *       GBK 文本几乎必然过不了 UTF-8 严格校验，反过来纯 ASCII 两种编码结果一致，
 *       不会误判。</li>
 * </ul>
 *
 * <p>解析遵循 RFC 4180：引号字段里可以有逗号、换行与双引号（写成 {@code ""}），
 * 引号外的空白按内容保留（不去 trim，靠 {@code "值"} 表达首尾空格是合法写法）。
 * 行分隔认 CRLF / LF / CR 三种。列数不齐时按最宽的一行补齐，缺的当空串——
 * 手工编辑的 CSV 很常见。
 */
public final class CsvTable {

    /** 解析结果：第一行表头 + 数据行。 */
    public record Table(List<String> columns, List<List<String>> rows) {
    }

    private CsvTable() {
    }

    /** 读文件：探测编码、剥 BOM、解析。 */
    public static Table read(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        return parse(new String(bytes, detectCharset(bytes)));
    }

    /**
     * 解析 CSV 文本，返回「表头 + 数据行」。
     *
     * <p>空行一律丢弃（编辑器里多敲的回车不算数据，中间的空行同样没有信息量）。
     * 全文为空或只剩空行返回 null——调用方据此报「文件是空的」。
     */
    public static Table parse(String text) {
        // UTF-16 的 BOM 在解码后落在开头；UTF-8 的 BOM 字节解出来也是它，统一剥掉
        String body = text.startsWith("\uFEFF") ? text.substring(1) : text;
        List<List<String>> rows = parseRows(body);
        rows.removeIf(CsvTable::isBlankRow);
        if (rows.isEmpty()) {
            return null;
        }
        int width = 0;
        for (List<String> row : rows) {
            width = Math.max(width, row.size());
        }
        List<String> header = normalize(rows.get(0), width);
        List<List<String>> data = new ArrayList<>(rows.size() - 1);
        for (int i = 1; i < rows.size(); i++) {
            data.add(normalize(rows.get(i), width));
        }
        return new Table(header, data);
    }

    /** 编码探测：BOM 优先，其次 UTF-8 严格校验，失败退 GBK。 */
    public static Charset detectCharset(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF
                && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            return StandardCharsets.UTF_8;
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return StandardCharsets.UTF_16LE;
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return StandardCharsets.UTF_16BE;
        }
        if (isValidUtf8(bytes)) {
            return StandardCharsets.UTF_8;
        }
        return Charset.forName("GBK");
    }

    /**
     * UTF-8 严格解码校验：任何非法序列都判失败。
     *
     * <p>GBK 的双字节序列在 UTF-8 里几乎必然撞出非法序列，
     * 所以这条校验能把两种编码分开。
     */
    private static boolean isValidUtf8(byte[] bytes) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            decoder.decode(java.nio.ByteBuffer.wrap(bytes));
            return true;
        } catch (java.nio.charset.CharacterCodingException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- 解析

    private static List<List<String>> parseRows(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        boolean anyCell = false;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i += 2;
                        continue;
                    }
                    quoted = false;
                    i++;
                    continue;
                }
                cell.append(c);
                i++;
                continue;
            }
            switch (c) {
                case '"' -> {
                    // 字段开头的引号才算「字段引号」；出现在内容中间的（abc"def）
                    // 按普通字符收下，宽容对待手写的 CSV
                    if (cell.isEmpty()) {
                        quoted = true;
                    } else {
                        cell.append('"');
                    }
                    anyCell = true;
                    i++;
                }
                case ',' -> {
                    current.add(cell.toString());
                    cell.setLength(0);
                    anyCell = true;
                    i++;
                }
                case '\r' -> {
                    i++;
                    if (i < text.length() && text.charAt(i) == '\n') {
                        i++;
                    }
                    endRow(rows, current, cell, anyCell);
                    current = new ArrayList<>();
                    cell.setLength(0);
                    anyCell = false;
                }
                case '\n' -> {
                    i++;
                    endRow(rows, current, cell, anyCell);
                    current = new ArrayList<>();
                    cell.setLength(0);
                    anyCell = false;
                }
                default -> {
                    cell.append(c);
                    anyCell = true;
                    i++;
                }
            }
        }
        // 最后一行没有换行符也算一行
        if (anyCell || !cell.isEmpty() || !current.isEmpty()) {
            endRow(rows, current, cell, anyCell);
        }
        return rows;
    }

    private static void endRow(List<List<String>> rows, List<String> current,
                               StringBuilder cell, boolean anyCell) {
        current.add(cell.toString());
        cell.setLength(0);
        rows.add(current);
    }

    private static boolean isBlankRow(List<String> row) {
        return row.stream().allMatch(cell -> cell == null || cell.strip().isEmpty());
    }

    /** 行长补齐到统一列数；表头也允许比某些数据行宽。 */
    private static List<String> normalize(List<String> row, int width) {
        List<String> cells = new ArrayList<>(row);
        while (cells.size() < width) {
            cells.add("");
        }
        return List.copyOf(cells);
    }
}
