import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** 打印 xlsx 某个 sheet 的前若干行，用竖线分隔单元格，便于肉眼判断列结构。 */
public final class XlsxDump {

    public static void main(String[] args) throws Exception {
        Path file = Paths.get(args[0]);
        int sheetIndex = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        int limit = args.length > 2 ? Integer.parseInt(args[2]) : 25;
        try (InputStream in = Files.newInputStream(file);
             Workbook wb = new XSSFWorkbook(in)) {
            Sheet s = wb.getSheetAt(sheetIndex);
            System.out.println("sheet=" + s.getSheetName() + " lastRow=" + s.getLastRowNum());
            int shown = 0;
            for (Row r : s) {
                if (shown++ >= limit) {
                    break;
                }
                StringBuilder line = new StringBuilder(String.format("%4d|", r.getRowNum() + 1));
                short last = r.getLastCellNum();
                for (int c = 0; c < last; c++) {
                    Cell cell = r.getCell(c);
                    String v = "";
                    if (cell != null && cell.getCellType() != CellType.BLANK) {
                        v = cell.getCellType() == CellType.NUMERIC
                                ? String.valueOf(cell.getNumericCellValue())
                                : cell.toString();
                    }
                    if (v.length() > 18) {
                        v = v.substring(0, 18) + "~";
                    }
                    line.append(v).append(" | ");
                }
                System.out.println(line);
            }
        }
    }
}
