import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.FileInputStream;
import java.nio.file.Path;

/** 打印每个单元格的存储类型、格式与显示值，用来核对「1.10 变 1.1」这类问题。 */
public final class XlsxTypes {

    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[0]);
        int maxRows = args.length > 1 ? Integer.parseInt(args[1]) : 30;
        DataFormatter fmt = new DataFormatter();
        try (XSSFWorkbook book = new XSSFWorkbook(new FileInputStream(file.toFile()))) {
            for (int s = 0; s < book.getNumberOfSheets(); s++) {
                Sheet sheet = book.getSheetAt(s);
                System.out.println("=== sheet " + sheet.getSheetName() + " rows=" + sheet.getLastRowNum());
                for (int r = 0; r <= Math.min(sheet.getLastRowNum(), maxRows); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        continue;
                    }
                    StringBuilder sb = new StringBuilder();
                    for (Cell cell : row) {
                        CellType type = cell.getCellType();
                        String shown = fmt.formatCellValue(cell);
                        String tag = switch (type) {
                            case STRING -> "S";
                            case NUMERIC -> "N";
                            case BLANK -> "B";
                            default -> type.name().substring(0, 1);
                        };
                        String numfmt = "";
                        if (type == CellType.NUMERIC && cell.getCellStyle() != null) {
                            numfmt = cell.getCellStyle().getDataFormatString();
                        }
                        sb.append('[').append(cell.getColumnIndex()).append(' ').append(tag);
                        if (!numfmt.isEmpty()) {
                            sb.append(' ').append(numfmt);
                        }
                        sb.append("] ").append(shown.length() > 30 ? shown.substring(0, 30) + "…" : shown).append("  ");
                    }
                    System.out.printf("r%-3d %s%n", r, sb);
                }
            }
        }
    }
}
