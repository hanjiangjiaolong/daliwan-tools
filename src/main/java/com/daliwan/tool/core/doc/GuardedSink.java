package com.daliwan.tool.core.doc;

import stirling.software.officeconvert.sheet.CellValue;
import stirling.software.officeconvert.sheet.Row;
import stirling.software.officeconvert.sheet.WorkbookSink;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 在写盘前拦一道，把「不该数值化」的单元格改回文本。
 *
 * <p>{@link TypedCellGuard} 的判据要用到整列信息（判断这一列的小数位是不是
 * 稳定的），而 {@link WorkbookSink} 是一行一行往下吐的，所以这里先把一张表的
 * 行缓存起来，等 {@code endSheet} 再按列统一修正后转发。缓存的是 {@link Row}
 * 本身，没有复制数据，几万行的量级可以忽略；真有超大的表就放弃修正直接透传，
 * 宁可保留上游的原始判断也不能把内存吃光。
 */
final class GuardedSink implements WorkbookSink {

    /** 单张工作表最多缓存多少行，超过就退化成原样转发。 */
    private static final int BUFFER_LIMIT = 50_000;

    private final WorkbookSink delegate;
    private final boolean enabled;
    private final List<Row> buffer = new ArrayList<>();
    private boolean overflow;

    GuardedSink(WorkbookSink delegate, boolean enabled) {
        this.delegate = delegate;
        this.enabled = enabled;
    }

    @Override
    public void startSheet(SheetSetup setup) throws IOException {
        flush();
        delegate.startSheet(setup);
    }

    @Override
    public void row(Row row) throws IOException {
        if (!enabled) {
            delegate.row(row);
            return;
        }
        buffer.add(row);
        if (buffer.size() > BUFFER_LIMIT) {
            overflow = true;
            flush();
        }
    }

    @Override
    public void endSheet(SheetEnd end) throws IOException {
        flush();
        delegate.endSheet(end);
    }

    @Override
    public void finish(String title, String author) throws IOException {
        flush();
        delegate.finish(title, author);
    }

    @Override
    public void close() throws IOException {
        delegate.close();
    }

    private void flush() throws IOException {
        if (buffer.isEmpty()) {
            return;
        }
        List<Row> rows = new ArrayList<>(buffer);
        buffer.clear();
        if (!enabled || overflow) {
            overflow = false;
            for (Row row : rows) {
                delegate.row(row);
            }
            return;
        }
        Map<Row.Cell, CellValue> refined = refine(rows);
        for (Row row : rows) {
            if (row.cells().isEmpty()) {
                delegate.row(row);
                continue;
            }
            List<Row.Cell> cells = new ArrayList<>(row.cells().size());
            for (Row.Cell cell : row.cells()) {
                CellValue value = refined.get(cell);
                cells.add(value == null ? cell
                        : new Row.Cell(cell.col(), value, cell.style(), cell.rowSpan(), cell.colSpan()));
            }
            delegate.row(new Row(row.index(), row.height(), cells));
        }
    }

    private static Map<Row.Cell, CellValue> refine(List<Row> rows) {
        Map<Integer, List<Row.Cell>> columns = new HashMap<>();
        for (Row row : rows) {
            for (Row.Cell cell : row.cells()) {
                columns.computeIfAbsent(cell.col(), key -> new ArrayList<>()).add(cell);
            }
        }
        Map<Row.Cell, CellValue> out = new IdentityHashMap<>();
        for (List<Row.Cell> column : columns.values()) {
            List<String> raw = new ArrayList<>(column.size());
            List<CellValue> values = new ArrayList<>(column.size());
            for (Row.Cell cell : column) {
                raw.add(cell.value().text());
                values.add(cell.value());
            }
            List<CellValue> fixed = TypedCellGuard.refine(raw, values);
            for (int i = 0; i < column.size(); i++) {
                if (fixed.get(i) != values.get(i)) {
                    out.put(column.get(i), fixed.get(i));
                }
            }
        }
        return out;
    }
}
