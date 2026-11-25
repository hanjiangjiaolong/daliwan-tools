import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import stirling.software.officeconvert.extract.PageData;
import stirling.software.officeconvert.extract.PageReader;
import stirling.software.officeconvert.layout.DocStats;
import stirling.software.officeconvert.layout.OcrText;
import stirling.software.officeconvert.layout.PageAnalyzer;
import stirling.software.officeconvert.layout.PageLayout;
import stirling.software.officeconvert.layout.LineBuilder;
import stirling.software.officeconvert.layout.Line;
import stirling.software.officeconvert.sheet.ConventionEvidence;
import stirling.software.officeconvert.sheet.Conventions;
import stirling.software.officeconvert.table.TableDetection;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** 打印每页表格的行几何：行号、列、上下边界、有无横线、文本。 */
public final class TableRows {

    public static void main(String[] args) throws Exception {
        Path pdf = Path.of(args[0]);
        int maxPages = args.length > 1 ? Integer.parseInt(args[1]) : 2;
        try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
            int total = doc.getNumberOfPages();
            PageReader reader = new PageReader(doc);
            DocStats stats = new DocStats();
            ConventionEvidence evidence = new ConventionEvidence();
            com.daliwan.tool.core.doc.WatermarkFilter.Counter counter =
                    new com.daliwan.tool.core.doc.WatermarkFilter.Counter();
            reader.read(0, total - 1, false, page -> page.glyphs().forEach(counter::add));
            com.daliwan.tool.core.doc.WatermarkFilter.Verdict verdict = counter.verdict();
            System.out.println("watermark=" + verdict.sizes() + " removed=" + verdict.removedChars()
                    + "/" + verdict.totalChars());
            reader.read(0, total - 1, false, page -> {
                PageData clean = com.daliwan.tool.core.doc.WatermarkFilter.strip(page, verdict);
                List<Line> lines = LineBuilder.build(OcrText.pageGlyphs(clean));
                stats.add(clean, lines);
                for (Line line : lines) {
                    line.words.forEach(w -> evidence.add(w.text));
                }
            });
            stats.finish(total);
            PageAnalyzer analyzer = new PageAnalyzer(stats, true);
            int[] shown = {0};
            reader.read(0, Math.min(total - 1, maxPages - 1), true, page -> {
                System.out.println("=== page " + (page.index() + 1) + " ===");
                PageData clean = com.daliwan.tool.core.doc.WatermarkFilter.strip(page, verdict);
                PageLayout layout = analyzer.analyze(clean);
                for (PageLayout.Band band : layout.bands()) {
                    for (PageLayout.Column column : band.columns()) {
                        for (PageLayout.Item item : column.items()) {
                            if (item instanceof PageLayout.TableItem t) {
                                dump(t);
                                shown[0]++;
                            }
                        }
                    }
                }
            });
            System.out.println("tables=" + shown[0]);
        }
    }

    private static void dump(PageLayout.TableItem item) {
        TableDetection.Found f = item.table();
        System.out.printf("-- table rows=%d cols=%d header=%d top=%.1f bottom=%.1f ruled=%b%n",
                f.rows(), f.cols(), f.headerRows(), f.top(), f.bottom(), f.ruled());
        com.daliwan.tool.core.doc.TableRowMerger.Result merged =
                com.daliwan.tool.core.doc.TableRowMerger.merge(
                        new PageLayout(null, java.util.List.of(new PageLayout.Band(0, 1000,
                                java.util.List.of(new PageLayout.Column(f.left(), f.right(),
                                        java.util.List.of(item))))), false,
                                java.util.List.of(), java.util.List.of(), java.util.List.of(),
                                java.util.List.of(), java.util.List.of()));
        System.out.println("   mergedRows=" + merged.mergedRows());
        for (int r = 0; r < f.rows(); r++) {
            List<TableDetection.FoundCell> row = new ArrayList<>();
            for (TableDetection.FoundCell c : f.cells()) {
                if (c.row() == r) {
                    row.add(c);
                }
            }
            row.sort((a, b) -> Integer.compare(a.col(), b.col()));
            StringBuilder sb = new StringBuilder();
            for (TableDetection.FoundCell c : row) {
                if (!c.text().isBlank()) {
                    sb.append("[").append(c.col());
                    if (c.colSpan() > 1) {
                        sb.append("-").append(c.col() + c.colSpan() - 1);
                    }
                    if (c.rowSpan() > 1) {
                        sb.append(" rs").append(c.rowSpan());
                    }
                    sb.append(" ").append((int) c.left()).append('-').append((int) c.right());
                    sb.append("] ");
                    sb.append(shorten(c.text()));
                }
            }
            float top = Float.NaN;
            float bottom = Float.NaN;
            boolean borderBottom = false;
            for (TableDetection.FoundCell c : row) {
                if (Float.isNaN(top)) {
                    top = c.top();
                }
                top = Math.min(top, c.top());
                bottom = Float.isNaN(bottom) ? c.bottom() : Math.max(bottom, c.bottom());
                borderBottom |= c.borderBottom();
            }
            System.out.printf("  r%-3d y=%.1f..%.1f bb=%-5b %s%n", r, top, bottom, borderBottom, sb);
        }
    }

    private static String shorten(String s) {
        String t = s.replace("\n", "\\n");
        return t.length() > 40 ? t.substring(0, 40) + "…" : t;
    }
}
