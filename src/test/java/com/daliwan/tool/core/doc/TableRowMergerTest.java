package com.daliwan.tool.core.doc;

import org.junit.jupiter.api.Test;
import stirling.software.officeconvert.extract.PageData;
import stirling.software.officeconvert.layout.PageLayout;
import stirling.software.officeconvert.layout.ParaDraft;
import stirling.software.officeconvert.table.TableDetection;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** {@link TableRowMerger} 的折行合并判据。 */
class TableRowMergerTest {

    private static final int COLS = 4;

    /** 造一个单元格：列宽 50，行高 20。 */
    private static TableDetection.FoundCell cell(int row, int col, float top, boolean borderBottom, String text) {
        float left = col * 50f;
        return new TableDetection.FoundCell(row, col, 1, 1, left, top, left + 50f, top + 20f,
                false, borderBottom, true, true, null,
                TableDetection.HAlign.GENERAL, TableDetection.VAlign.TOP, text);
    }

    private static TableDetection.Found found(boolean ruled, List<TableDetection.FoundCell> cells, int rows) {
        return build(ruled, cells, rows);
    }

    private static TableDetection.Found build(boolean ruled, List<TableDetection.FoundCell> cells, int rows) {
        float top = Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        for (TableDetection.FoundCell cell : cells) {
            top = Math.min(top, cell.top());
            bottom = Math.max(bottom, cell.bottom());
        }
        if (cells.isEmpty()) {
            top = 0;
            bottom = 0;
        }
        return new TableDetection.Found(rows, COLS, new float[]{0, 50, 100, 150, 200}, ruled, 0, 2f,
                cells, 0, top, 200, bottom);
    }

    private static PageLayout.TableItem item(TableDetection.Found found) {
        float[] edges = new float[found.rows() + 1];
        for (int i = 0; i <= found.rows(); i++) {
            edges[i] = i * 20f;
        }
        return new PageLayout.TableItem(found, List.of(), edges, 2f);
    }

    private static String textAt(PageLayout.TableItem item, int row, int col) {
        for (TableDetection.FoundCell cell : item.table().cells()) {
            if (cell.row() == row && cell.col() == col) {
                return cell.text();
            }
        }
        return null;
    }

    @Test
    void mergesWrappedRowInRuledTable() {
        TableDetection.Found found = found(true, List.of(
                cell(0, 0, 100, false, "8"),
                cell(0, 1, 100, false, "100205590307"),
                cell(1, 1, 120, true, "0MM,类型敲击梅花")), 2);

        TableRowMerger.Table merged = TableRowMerger.mergeTable(item(found));

        assertEquals(1, merged.mergedRows());
        assertEquals(1, merged.item().table().rows());
        assertEquals("100205590307\n0MM,类型敲击梅花", textAt(merged.item(), 0, 1));
    }

    @Test
    void mergesComplementaryColumnsInRuledTable() {
        // 文本列在上一行、数字列在下一行（单元格垂直居中造成的错行）。
        TableDetection.Found found = found(true, List.of(
                cell(0, 2, 100, false, "需求描述"),
                cell(1, 0, 120, true, "40"),
                cell(1, 1, 120, true, "100378375426")), 2);

        TableRowMerger.Table merged = TableRowMerger.mergeTable(item(found));

        assertEquals(1, merged.mergedRows());
        assertEquals("需求描述", textAt(merged.item(), 0, 2));
        assertEquals("40", textAt(merged.item(), 0, 0));
    }

    @Test
    void keepsRowWithOwnFirstColumn() {
        TableDetection.Found found = found(true, List.of(
                cell(0, 0, 100, false, "8"),
                cell(1, 0, 120, true, "9"),
                cell(1, 1, 120, true, "100151873193")), 2);

        assertEquals(0, TableRowMerger.mergeTable(item(found)).mergedRows());
    }

    @Test
    void keepsRowSeparatedByBorder() {
        TableDetection.Found found = found(true, List.of(
                cell(0, 0, 100, true, "8"),
                cell(1, 1, 125, true, "续行")), 2);

        assertEquals(0, TableRowMerger.mergeTable(item(found)).mergedRows());
    }

    @Test
    void keepsRowWithLargeGap() {
        TableDetection.Found found = found(true, List.of(
                cell(0, 0, 100, false, "8"),
                cell(1, 1, 200, true, "很远的一行")), 2);

        assertEquals(0, TableRowMerger.mergeTable(item(found)).mergedRows());
    }

    @Test
    void keepsRowsWithRowSpan() {
        TableDetection.FoundCell span = new TableDetection.FoundCell(0, 1, 2, 1, 50, 100, 100, 140,
                false, false, true, true, null, TableDetection.HAlign.GENERAL, TableDetection.VAlign.TOP, "跨两行");
        TableDetection.Found found = found(true, List.of(
                cell(0, 0, 100, false, "8"),
                span,
                cell(1, 2, 120, true, "续行")), 2);

        assertEquals(0, TableRowMerger.mergeTable(item(found)).mergedRows());
    }

    @Test
    void mergesWrappedRowWithoutRules() {
        // 没有框线时靠几何判断：首列空、单元格更少、横向落在上一行里。
        TableDetection.Found found = found(false, List.of(
                cell(0, 0, 100, false, "8"),
                cell(0, 1, 100, false, "敲击梅花扳手4851 9规格型号48519（60mm）"),
                cell(1, 1, 122, false, "0MM,类型敲击梅花")), 2);

        TableRowMerger.Table merged = TableRowMerger.mergeTable(item(found));

        assertEquals(1, merged.mergedRows());
        assertEquals("敲击梅花扳手4851 9规格型号48519（60mm）\n0MM,类型敲击梅花",
                textAt(merged.item(), 0, 1));
    }

    @Test
    void keepsMissalignedRowWithoutRules() {
        // 水平方向完全错开，且没有框线信息，不能判成续行。
        TableDetection.Found found = found(false, List.of(
                cell(0, 0, 100, false, "8"),
                cell(0, 1, 100, false, "短文本"),
                cell(1, 3, 122, false, "另一列的内容")), 2);

        assertEquals(0, TableRowMerger.mergeTable(item(found)).mergedRows());
    }

    @Test
    void mergesRowOnNextPage() {
        PageLayout previous = page(0, 842, true, List.of(
                cell(0, 0, 700, false, "14"),
                cell(0, 1, 700, false, "100079353478")));
        PageLayout current = page(1, 842, true, List.of(
                cell(0, 3, 46, true, "列手动扳手"),
                cell(1, 0, 120, true, "15")));

        TableRowMerger.Chain chain = TableRowMerger.chain(previous, current);

        assertEquals(1, chain.mergedRows());
        assertEquals(1, table(chain.current()).table().rows());
        assertEquals("列手动扳手", textAt(table(chain.previous()), 0, 3));
    }

    @Test
    void keepsPageBreakThatStartsNewRecord() {
        // 下一页第一行有序号，说明是新记录，不是上一页的续行。
        PageLayout previous = page(0, 842, true, List.of(
                cell(0, 0, 700, false, "14"),
                cell(0, 1, 700, false, "100079353478")));
        PageLayout current = page(1, 842, true, List.of(
                cell(0, 0, 46, true, "15"),
                cell(0, 1, 46, true, "100341570133")));

        assertEquals(0, TableRowMerger.chain(previous, current).mergedRows());
    }

    private static PageLayout page(int index, float height, boolean ruled, List<TableDetection.FoundCell> cells) {
        int rows = 0;
        for (TableDetection.FoundCell cell : cells) {
            rows = Math.max(rows, cell.row() + 1);
        }
        TableDetection.Found found = build(ruled, new ArrayList<>(cells), rows);
        PageData data = new PageData(index, 595, height, 0, List.of(), List.of(), List.of(), null, List.of());
        PageLayout.TableItem tableItem = new PageLayout.TableItem(found, List.of(),
                new float[]{0, 20, 40, 60}, 2f);
        PageLayout.Column column = new PageLayout.Column(0, 200, List.of(tableItem));
        PageLayout.Band band = new PageLayout.Band(0, height, List.of(column));
        return new PageLayout(data, List.of(band), false, List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static PageLayout.TableItem table(PageLayout layout) {
        for (PageLayout.Band band : layout.bands()) {
            for (PageLayout.Column column : band.columns()) {
                for (PageLayout.Item item : column.items()) {
                    if (item instanceof PageLayout.TableItem table) {
                        return table;
                    }
                }
            }
        }
        return null;
    }

    @Test
    void leavesEmptyLayoutAlone() {
        assertSame(null, TableRowMerger.merge(null).layout());
        assertEquals(0, TableRowMerger.merge(null).mergedRows());
    }
}
