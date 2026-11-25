import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import stirling.software.officeconvert.PdfToXlsx;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** 对比 PdfToXlsx 三种分表模式在同一份 PDF 上的产出差异。 */
public final class XlsxModes {

    public static void main(String[] args) throws Exception {
        Path dir = Paths.get("target/xlsxcmp");
        Files.createDirectories(dir);
        for (String arg : args) {
            Path pdf = Paths.get(arg);
            System.out.println("===== " + pdf.getFileName() + " =====");
            try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
                PDFTextStripper stripper = new PDFTextStripper();
                String text = stripper.getText(doc);
                System.out.println("页数=" + doc.getNumberOfPages() + " 文本层字符数=" + text.strip().length());
            }
            Path sub = Files.createDirectories(dir.resolve(pdf.getParent().getFileName().toString()));
            for (PdfToXlsx.Sheets mode : PdfToXlsx.Sheets.values()) {
                Path out = sub.resolve(mode + ".xlsx");
                long start = System.currentTimeMillis();
                try {
                    PdfToXlsx.convert(pdf, out, PdfToXlsx.Options.defaults().withSheets(mode));
                    long ms = System.currentTimeMillis() - start;
                    report(mode, out, ms);
                } catch (Exception e) {
                    System.out.println("  " + mode + " 失败: " + e);
                }
            }
        }
    }

    private static void report(PdfToXlsx.Sheets mode, Path file, long ms) throws Exception {
        try (InputStream in = Files.newInputStream(file);
             Workbook wb = new XSSFWorkbook(in)) {
            int sheets = wb.getNumberOfSheets();
            int rows = 0;
            int filled = 0;
            int merges = 0;
            int maxCols = 0;
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < sheets; i++) {
                Sheet s = wb.getSheetAt(i);
                merges += s.getNumMergedRegions();
                maxCols = Math.max(maxCols, s.getRow(0) == null ? 0 : s.getRow(0).getLastCellNum());
                for (Row r : s) {
                    rows++;
                    for (Cell c : r) {
                        if (c.getCellType() != org.apache.poi.ss.usermodel.CellType.BLANK) {
                            filled++;
                        }
                    }
                }
                if (i < 3) {
                    names.append(s.getSheetName()).append("[").append(s.getLastRowNum() + 1).append("行] ");
                }
            }
            System.out.printf("  %-7s %3d sheet, %5d 行, %6d 非空格, %3d 合并区, 首行宽 %d, %dms | %s%n",
                    mode, sheets, rows, filled, merges, maxCols, ms, names.toString().strip());
        }
    }
}
