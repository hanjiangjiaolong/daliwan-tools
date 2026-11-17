package com.daliwan.tool.core;

import java.io.IOException;
import java.nio.file.Path;

/**
 * CSV → XLSX：表头进首行，数据照搬，其余交给 {@link XlsxExporter}。
 *
 * <p>列宽、数值转换、表头样式都是现成的——CSV 单元格全是文本，
 * 导出器会把能当数字的转成数值（15 位以内），长编号留文本不被科学计数法吃掉。
 * 这一步正是 CSV 最吃亏的地方：Excel 打开 CSV 时这些全靠猜。
 *
 * <p>工作表名取 CSV 文件名（去掉扩展名），非法字符由导出器清洗。
 */
public final class CsvToXlsxConverter {

    private CsvToXlsxConverter() {
    }

    /**
     * 转换。
     *
     * @param source 源 CSV
     * @param target 目标 xlsx
     * @throws IOException          读文件或写文件失败
     * @throws IllegalArgumentException 文件内容为空（没有任何数据行）
     */
    public static void convert(Path source, Path target) throws IOException {
        CsvTable.Table table = CsvTable.read(source);
        if (table == null) {
            throw new IllegalArgumentException("CSV 文件是空的，没有可转换的数据");
        }
        XlsxExporter.write(target, sheetName(source), table.columns(), table.rows());
    }

    /** 工作表名：源文件名去掉扩展名。 */
    static String sheetName(Path source) {
        String name = source.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
