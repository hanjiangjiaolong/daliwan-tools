package com.daliwan.tool.core.doc;

import stirling.software.officeconvert.layout.PageLayout;
import stirling.software.officeconvert.layout.ParaDraft;
import stirling.software.officeconvert.table.TableDetection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 把「一个单元格里的文字被折成多行」还原成一行。
 *
 * <p>PDF 的表格线和文字位置是两套东西：一条记录的「需求描述」有三四十个字，
 * 在 PDF 上会折成两三行，但并不一定有对应的横向表格线。没有框线时表格识别
 * 只能按文字基线切行，于是一条记录变成好几行 —— 首行有序号和编码，后续几行
 * 只有长文本那几列，导出 xlsx 后看上去就像「一行数据占四五格」。
 *
 * <p>这里在<b>版面层</b>把这些行并回一条，判据全部来自 PDF 的真实坐标，
 * 而不是「首列为空就并」这种文本猜测：
 * <ol>
 *   <li><b>首列</b>（表格最左的非空列）上一行有值、本行没有 —— 说明本行不是
 *       一条新记录的起点；</li>
 *   <li><b>纵向连贯</b>：本行顶边与上一行底边的间隙不超过上一行高度的 60%，
 *       也就是紧贴着下一行，而不是隔着一段段落间距；</li>
 *   <li><b>横向对齐</b>：本行至少一半的有值单元格，在水平方向上落在上一行
 *       某个单元格的范围里（重叠过半）；</li>
 *   <li>两行里都不能有跨行（rowSpan &gt; 1）的单元格，避免破坏真正的合并区。</li>
 * </ol>
 *
 * <p>四条同时成立才合并，所以「序号列空着但确实是一条新记录」这种正常表格
 * 不会被误伤：新记录通常与上一行隔着正常行距，或者横向对不上。
 *
 * <p>合并只改版面数据，后面的表格识别、列宽、表头、类型推断全部照常跑，
 * 所以不会和上游的识别规则打架。
 */
public final class TableRowMerger {

    /** 允许的行间间隙，相对上一行高度。折行的行距接近 0，独立记录通常大于一行。 */
    private static final float MAX_GAP_RATIO = 0.6f;

    /** 允许相邻两行轻微重叠（坐标误差），但不允许本行明显跑到上一行上面。 */
    private static final float MIN_GAP = -2f;

    /** 水平重叠比例：本行单元格有这么多落在上一行某格内就算对齐。 */
    private static final float OVERLAP_SHARE = 0.5f;

    /** 表格要贴到页面这个比例的边缘，才认为它跨页接着上一页。 */
    private static final float PAGE_EDGE_SHARE = 0.35f;

    /**
     * 合并结果。
     *
     * @param layout     处理后的版面
     * @param mergedRows 被并掉的行数
     */
    public record Result(PageLayout layout, int mergedRows) {
    }

    /**
     * 跨页串联的结果。
     *
     * @param previous   上一页（可能被追加了内容）
     * @param current    当前页（可能被删掉了页首的续行）
     * @param mergedRows 被并掉的行数
     */
    public record Chain(PageLayout previous, PageLayout current, int mergedRows) {
    }

    private TableRowMerger() {
    }

    /**
     * 处理一整页的版面。
     *
     * @param layout 页面版面，可以为 null
     */
    public static Result merge(PageLayout layout) {
        if (layout == null || layout.bands().isEmpty()) {
            return new Result(layout, 0);
        }
        int merged = 0;
        List<PageLayout.Band> bands = new ArrayList<>(layout.bands().size());
        for (PageLayout.Band band : layout.bands()) {
            List<PageLayout.Column> columns = new ArrayList<>(band.columns().size());
            for (PageLayout.Column column : band.columns()) {
                List<PageLayout.Item> items = new ArrayList<>(column.items().size());
                for (PageLayout.Item item : column.items()) {
                    if (item instanceof PageLayout.TableItem table) {
                        Table merged2 = mergeTable(table);
                        merged += merged2.mergedRows();
                        items.add(merged2.item());
                    } else {
                        items.add(item);
                    }
                }
                columns.add(new PageLayout.Column(column.left(), column.right(), items));
            }
            bands.add(new PageLayout.Band(band.top(), band.bottom(), columns));
        }
        PageLayout out = new PageLayout(layout.page(), bands, layout.ocrText(), layout.decorations(),
                layout.notes(), layout.noteContinuation(), layout.furniture(), layout.veils(), layout.textPaint());
        return new Result(out, merged);
    }

    record Table(PageLayout.TableItem item, int mergedRows) {
    }

    /**
     * 把上一页表格的最后一行和本页表格的第一行接起来。
     *
     * <p>一个格子里的文字被分页切开时，下一页顶部会出现几条「首列为空」的行：
     * 它们在内容上属于上一页最后那条记录，但表格检测是按页做的，只能当成新行。
     * 这里在写盘前把两页接一次，条件是：
     * <ol>
     *   <li>上一页的表格贴到页面底部、本页的表格贴到页面顶部（确实是被分页截断的）；</li>
     *   <li>本页首行<b>没有顶线</b> —— 横线画在上一页，说明它上面还有内容；</li>
     *   <li>本页首行首列是空的，而上一页末行首列有值；</li>
     *   <li>本页首行明显比整行窄（只是半个格子，不是一条新记录）。</li>
     * </ol>
     */
    public static Chain chain(PageLayout previous, PageLayout current) {
        if (previous == null || current == null || previous.page() == null || current.page() == null) {
            return new Chain(previous, current, 0);
        }
        PageLayout.TableItem tail = table(previous, false);
        PageLayout.TableItem head = table(current, true);
        if (tail == null || head == null) {
            return new Chain(previous, current, 0);
        }
        TableDetection.Found a = tail.table();
        TableDetection.Found b = head.table();
        if (a.rows() < 1 || b.rows() < 1) {
            return new Chain(previous, current, 0);
        }
        if (a.bottom() < previous.page().height() * (1 - PAGE_EDGE_SHARE)
                || b.top() > current.page().height() * PAGE_EDGE_SHARE) {
            return new Chain(previous, current, 0);
        }
        int ra = lastFilledRow(a);
        int rb = firstFilledRow(b);
        if (ra < 0 || rb < 0) {
            return new Chain(previous, current, 0);
        }
        List<Integer> above = filledIn(a, ra);
        List<Integer> below = filledIn(b, rb);
        if (above.isEmpty() || below.isEmpty() || below.size() >= a.cols()) {
            return new Chain(previous, current, 0);
        }
        if (spans(above, a.cells()) || spans(below, b.cells())) {
            return new Chain(previous, current, 0);
        }
        int firstCol = firstCol(a.cells());
        if (firstCol < 0 || cellAt(above, firstCol, a.cells()) == null
                || cellAt(below, firstCol, b.cells()) != null) {
            return new Chain(previous, current, 0);
        }
        // 只是半个格子：要么占的列比上一页末行少，要么和它完全不重叠。
        // 新记录不会长成这样 —— 它至少会把序号列填上（上面已经拦掉了）。
        if (below.size() >= above.size() && !disjointAcross(above, a.cells(), below, b.cells())) {
            return new Chain(previous, current, 0);
        }

        List<TableDetection.FoundCell> moved = new ArrayList<>(below.size());
        List<List<ParaDraft>> movedParas = new ArrayList<>(below.size());
        boolean hasParas = head.cellParas() != null && head.cellParas().size() == b.cells().size();
        for (int i : below) {
            moved.add(b.cells().get(i));
            movedParas.add(hasParas ? head.cellParas().get(i) : List.of());
        }
        PageLayout.TableItem mergedTail = appendToRow(tail, ra, moved, movedParas);
        PageLayout.TableItem trimmedHead = dropRow(head, rb);
        return new Chain(replace(previous, tail, mergedTail), replace(current, head, trimmedHead), 1);
    }

    private static PageLayout.TableItem table(PageLayout layout, boolean first) {
        PageLayout.TableItem found = null;
        for (PageLayout.Band band : layout.bands()) {
            for (PageLayout.Column column : band.columns()) {
                for (PageLayout.Item item : column.items()) {
                    if (item instanceof PageLayout.TableItem table) {
                        if (found == null || (first ? table.top() < found.top() : table.top() > found.top())) {
                            found = table;
                        }
                    }
                }
            }
        }
        return found;
    }

    private static PageLayout replace(PageLayout layout, PageLayout.TableItem target,
            PageLayout.TableItem replacement) {
        List<PageLayout.Band> bands = new ArrayList<>(layout.bands().size());
        for (PageLayout.Band band : layout.bands()) {
            List<PageLayout.Column> columns = new ArrayList<>(band.columns().size());
            for (PageLayout.Column column : band.columns()) {
                List<PageLayout.Item> items = new ArrayList<>(column.items().size());
                for (PageLayout.Item item : column.items()) {
                    items.add(item == target ? replacement : item);
                }
                columns.add(new PageLayout.Column(column.left(), column.right(), items));
            }
            bands.add(new PageLayout.Band(band.top(), band.bottom(), columns));
        }
        return new PageLayout(layout.page(), bands, layout.ocrText(), layout.decorations(),
                layout.notes(), layout.noteContinuation(), layout.furniture(), layout.veils(), layout.textPaint());
    }

    private static int lastFilledRow(TableDetection.Found found) {
        for (int r = found.rows() - 1; r >= 0; r--) {
            if (!filledIn(found, r).isEmpty()) {
                return r;
            }
        }
        return -1;
    }

    private static int firstFilledRow(TableDetection.Found found) {
        for (int r = 0; r < found.rows(); r++) {
            if (!filledIn(found, r).isEmpty()) {
                return r;
            }
        }
        return -1;
    }

    private static List<Integer> filledIn(TableDetection.Found found, int row) {
        List<Integer> out = new ArrayList<>();
        List<TableDetection.FoundCell> cells = found.cells();
        for (int i = 0; i < cells.size(); i++) {
            TableDetection.FoundCell cell = cells.get(i);
            if (cell.row() == row && !cell.text().isBlank()) {
                out.add(i);
            }
        }
        return out;
    }

    private static PageLayout.TableItem appendToRow(PageLayout.TableItem item, int row,
            List<TableDetection.FoundCell> moved, List<List<ParaDraft>> movedParas) {
        TableDetection.Found found = item.table();
        List<TableDetection.FoundCell> cells = new ArrayList<>(found.cells());
        List<List<ParaDraft>> paras = item.cellParas();
        boolean hasParas = paras != null && paras.size() == found.cells().size();
        List<List<ParaDraft>> outParas = hasParas ? new ArrayList<>(paras) : List.of();
        for (int k = 0; k < moved.size(); k++) {
            TableDetection.FoundCell cell = moved.get(k);
            int at = -1;
            for (int i = 0; i < cells.size(); i++) {
                TableDetection.FoundCell other = cells.get(i);
                if (other.row() == row && other.col() == cell.col()
                        && other.colSpan() == cell.colSpan()) {
                    at = i;
                    break;
                }
            }
            if (at >= 0) {
                cells.set(at, join(cells.get(at), cell));
                if (hasParas) {
                    outParas.set(at, concat(outParas.get(at), movedParas.get(k)));
                }
            } else {
                cells.add(withRow(cell, row));
                if (hasParas) {
                    outParas.add(movedParas.get(k));
                }
            }
        }
        TableDetection.Found merged = new TableDetection.Found(found.rows(), found.cols(), found.colEdges(),
                found.ruled(), found.headerRows(), found.padding(), cells,
                found.left(), found.top(), found.right(), found.bottom());
        return new PageLayout.TableItem(merged, outParas, edges(found.rows(), found, cells), item.pad());
    }

    private static PageLayout.TableItem dropRow(PageLayout.TableItem item, int row) {
        TableDetection.Found found = item.table();
        List<TableDetection.FoundCell> cells = new ArrayList<>(found.cells().size());
        List<List<ParaDraft>> paras = item.cellParas();
        boolean hasParas = paras != null && paras.size() == found.cells().size();
        List<List<ParaDraft>> outParas = hasParas ? new ArrayList<>(paras.size()) : List.of();
        for (int i = 0; i < found.cells().size(); i++) {
            TableDetection.FoundCell cell = found.cells().get(i);
            if (cell.row() == row) {
                continue;
            }
            cells.add(cell.row() > row ? withRow(cell, cell.row() - 1) : cell);
            if (hasParas) {
                outParas.add(paras.get(i));
            }
        }
        int rows = found.rows() - 1;
        int header = found.headerRows() > row ? found.headerRows() - 1 : found.headerRows();
        TableDetection.Found trimmed = new TableDetection.Found(rows, found.cols(), found.colEdges(),
                found.ruled(), Math.max(0, header), found.padding(), cells,
                found.left(), found.top(), found.right(), found.bottom());
        return new PageLayout.TableItem(trimmed, outParas, edges(rows, found, cells), item.pad());
    }

    /**
     * 合并一张表格里的折行。
     *
     * @return 新的表格项与被并掉的行数
     */
    static Table mergeTable(PageLayout.TableItem item) {
        TableDetection.Found found = item.table();
        int rows = found.rows();
        if (rows < 2 || found.cells().isEmpty()) {
            return new Table(item, 0);
        }
        List<TableDetection.FoundCell> cells = found.cells();
        List<List<Integer>> byRow = new ArrayList<>(rows);
        for (int r = 0; r < rows; r++) {
            byRow.add(new ArrayList<>());
        }
        // 只记「有字」的单元格：表格检测会给每个网格位置都产一个空 cell，
        // 拿它们的数量做判断会让每条记录的单元格数看起来一样多。
        for (int i = 0; i < cells.size(); i++) {
            TableDetection.FoundCell cell = cells.get(i);
            if (cell.row() >= 0 && cell.row() < rows && !cell.text().isBlank()) {
                byRow.get(cell.row()).add(i);
            }
        }

        int firstCol = firstCol(cells);
        if (firstCol < 0) {
            return new Table(item, 0);
        }

        // 逐行扫描，记住上一行是不是「一条记录的起点」。全空行不参与判断。
        int[] into = new int[rows];
        java.util.Arrays.fill(into, -1);
        float[] bottom = new float[rows];
        for (int r = 0; r < rows; r++) {
            bottom[r] = bottomOf(byRow.get(r), cells);
        }
        int anchor = -1;
        int last = -1;
        List<Integer> group = new ArrayList<>();
        int count = 0;
        for (int r = 0; r < rows; r++) {
            List<Integer> current = byRow.get(r);
            if (allBlank(current, cells)) {
                continue;
            }
            if (anchor >= 0 && continues(found.ruled(), firstCol, last, group, current, cells, bottom[anchor])) {
                into[r] = anchor;
                group.addAll(current);
                last = r;
                count++;
                // 合并后这一行的底边下移，供下一轮判断「是否还贴着」。
                bottom[anchor] = Math.max(bottom[anchor], bottom[r]);
            } else {
                anchor = r;
                last = r;
                group = new ArrayList<>(current);
            }
        }
        if (count == 0) {
            return new Table(item, 0);
        }

        int[] map = new int[rows];
        int kept = 0;
        for (int r = 0; r < rows; r++) {
            map[r] = into[r] >= 0 ? -1 : kept++;
        }

        List<TableDetection.FoundCell> outCells = new ArrayList<>(cells.size());
        List<List<ParaDraft>> paras = item.cellParas();
        boolean hasParas = paras != null && paras.size() == cells.size();
        List<List<ParaDraft>> outParas = hasParas ? new ArrayList<>(cells.size()) : List.of();
        Map<Integer, Integer> slot = new HashMap<>();
        for (int i = 0; i < cells.size(); i++) {
            TableDetection.FoundCell cell = cells.get(i);
            int row = cell.row();
            if (row < 0 || row >= rows || map[row] < 0) {
                continue;
            }
            slot.put(i, outCells.size());
            outCells.add(withRow(cell, map[row]));
            if (hasParas) {
                outParas.add(paras.get(i));
            }
        }
        for (int r = 0; r < rows; r++) {
            int target = into[r];
            if (target < 0) {
                continue;
            }
            for (int i : byRow.get(r)) {
                TableDetection.FoundCell current = cells.get(i);
                int match = bestMatch(current, byRow.get(target), cells);
                if (match >= 0) {
                    int at = slot.get(match);
                    outCells.set(at, join(outCells.get(at), current));
                    if (hasParas) {
                        outParas.set(at, concat(outParas.get(at), paras.get(i)));
                    }
                } else {
                    outCells.add(withRow(current, map[target]));
                    if (hasParas) {
                        outParas.add(paras.get(i));
                    }
                }
            }
        }

        float[] edges = edges(kept, found, outCells);
        int header = found.headerRows();
        for (int r = 0; r < Math.min(header, rows); r++) {
            if (into[r] >= 0) {
                header--;
            }
        }
        TableDetection.Found merged = new TableDetection.Found(kept, found.cols(), found.colEdges(),
                found.ruled(), Math.max(0, header), found.padding(), outCells,
                found.left(), found.top(), found.right(), found.bottom());
        return new Table(new PageLayout.TableItem(merged, outParas, edges, item.pad()), count);
    }

    /**
     * 本行是不是当前这一组（已经并起来的若干行）的续行。
     *
     * <p>有框线的表格靠<b>横线</b>判断：表格检测已经知道每个单元格的四条边在不在，
     * 组里最后一行底下没有横线，就说明两行在 PDF 上属于同一个格子，只是文字折了
     * 或者数字列垂直居中后错开了行。
     *
     * <p>没框线的表格没有边的信息可用，只能看几何关系：首列空、单元格更少、
     * 横向落在上一行的格子里。
     *
     * @param last   组里最后一行的行号
     * @param group  组内已有文字的单元格索引
     * @param bottom 组的底边
     */
    private static boolean continues(boolean ruled, int firstCol, int last, List<Integer> group,
            List<Integer> current, List<TableDetection.FoundCell> cells, float bottom) {
        if (current.isEmpty() || group.isEmpty()) {
            return false;
        }
        // 有跨行单元格时不碰，交给上游的合并逻辑。
        if (spans(group, cells) || spans(current, cells)) {
            return false;
        }
        float top = Float.MAX_VALUE;
        for (int i : group) {
            top = Math.min(top, cells.get(i).top());
        }
        float height = bottom - top;
        float gap = topOf(current, cells) - bottom;
        if (gap < MIN_GAP || gap > Math.max(1.5f, MAX_GAP_RATIO * height)) {
            return false;
        }
        // 首列：这一组有、本行没有，说明本行是组内内容的续行。
        boolean firstEmpty = cellAt(group, firstCol, cells) != null
                && cellAt(current, firstCol, cells) == null;
        if (ruled) {
            if (hasBorder(cells, last)) {
                return false;
            }
            // 列完全错开也是同一个格子的两半（文本列在上、数字列在下）。
            boolean complementary = disjoint(group, current, cells);
            return firstEmpty || complementary;
        }
        if (!firstEmpty || current.size() >= group.size()) {
            return false;
        }
        int aligned = 0;
        for (int i : current) {
            if (overlapsAny(cells.get(i), group, cells)) {
                aligned++;
            }
        }
        return aligned > 0 && aligned * 2 >= current.size();
    }

    /** 这一行的下边有没有横线（只要有一个单元格画了就认为有分隔）。 */
    private static boolean hasBorder(List<TableDetection.FoundCell> cells, int row) {
        for (TableDetection.FoundCell cell : cells) {
            if (cell.row() == row && cell.borderBottom()) {
                return true;
            }
        }
        return false;
    }

    /** 两行占用的列是否完全错开。 */
    private static boolean disjoint(List<Integer> prev, List<Integer> current,
            List<TableDetection.FoundCell> cells) {
        return disjointAcross(prev, cells, current, cells);
    }

    /** 两份不同表格里的行，占用的列是否完全错开。 */
    private static boolean disjointAcross(List<Integer> prev, List<TableDetection.FoundCell> prevCells,
            List<Integer> current, List<TableDetection.FoundCell> currentCells) {
        for (int a : prev) {
            int left = prevCells.get(a).col();
            int right = left + prevCells.get(a).colSpan();
            for (int b : current) {
                int otherLeft = currentCells.get(b).col();
                int otherRight = otherLeft + currentCells.get(b).colSpan();
                if (left < otherRight && otherLeft < right) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean spans(List<Integer> row, List<TableDetection.FoundCell> cells) {
        for (int i : row) {
            TableDetection.FoundCell cell = cells.get(i);
            if (cell.rowSpan() > 1) {
                return true;
            }
        }
        return false;
    }

    private static TableDetection.FoundCell cellAt(List<Integer> row, int col, List<TableDetection.FoundCell> cells) {
        for (int i : row) {
            TableDetection.FoundCell cell = cells.get(i);
            if (cell.col() <= col && col < cell.col() + cell.colSpan()) {
                return cell;
            }
        }
        return null;
    }

    private static boolean overlapsAny(TableDetection.FoundCell cell, List<Integer> row,
            List<TableDetection.FoundCell> cells) {
        float width = cell.right() - cell.left();
        if (width <= 0) {
            return false;
        }
        for (int i : row) {
            TableDetection.FoundCell other = cells.get(i);
            float overlap = Math.min(cell.right(), other.right()) - Math.max(cell.left(), other.left());
            float min = Math.min(width, other.right() - other.left());
            if (min > 0 && overlap >= OVERLAP_SHARE * min) {
                return true;
            }
        }
        return false;
    }

    private static int bestMatch(TableDetection.FoundCell cell, List<Integer> row,
            List<TableDetection.FoundCell> cells) {
        int best = -1;
        float bestOverlap = 0;
        for (int i : row) {
            TableDetection.FoundCell other = cells.get(i);
            float overlap = Math.min(cell.right(), other.right()) - Math.max(cell.left(), other.left());
            if (overlap > bestOverlap) {
                bestOverlap = overlap;
                best = i;
            }
        }
        if (best < 0) {
            return -1;
        }
        float width = Math.min(cell.right() - cell.left(), cells.get(best).right() - cells.get(best).left());
        return width > 0 && bestOverlap >= OVERLAP_SHARE * width ? best : -1;
    }

    private static TableDetection.FoundCell join(TableDetection.FoundCell prev, TableDetection.FoundCell next) {
        String text = prev.text().isEmpty() ? next.text()
                : next.text().isEmpty() ? prev.text() : prev.text() + "\n" + next.text();
        return new TableDetection.FoundCell(prev.row(), prev.col(), prev.rowSpan(), prev.colSpan(),
                Math.min(prev.left(), next.left()), Math.min(prev.top(), next.top()),
                Math.max(prev.right(), next.right()), Math.max(prev.bottom(), next.bottom()),
                prev.borderTop(), prev.borderBottom() || next.borderBottom(),
                prev.borderLeft(), prev.borderRight(), prev.fill(), prev.hAlign(), prev.vAlign(), text);
    }

    private static TableDetection.FoundCell withRow(TableDetection.FoundCell cell, int row) {
        if (cell.row() == row) {
            return cell;
        }
        return new TableDetection.FoundCell(row, cell.col(), cell.rowSpan(), cell.colSpan(),
                cell.left(), cell.top(), cell.right(), cell.bottom(), cell.borderTop(), cell.borderBottom(),
                cell.borderLeft(), cell.borderRight(), cell.fill(), cell.hAlign(), cell.vAlign(), cell.text());
    }

    private static List<ParaDraft> concat(List<ParaDraft> prev, List<ParaDraft> next) {
        if (prev == null || prev.isEmpty()) {
            return next == null ? List.of() : next;
        }
        if (next == null || next.isEmpty()) {
            return prev;
        }
        List<ParaDraft> out = new ArrayList<>(prev.size() + next.size());
        out.addAll(prev);
        out.addAll(next);
        return out;
    }

    private static float[] edges(int rows, TableDetection.Found found, List<TableDetection.FoundCell> cells) {
        float[] out = new float[rows + 1];
        out[0] = found.top();
        for (int r = 1; r < rows; r++) {
            float top = Float.NaN;
            for (TableDetection.FoundCell cell : cells) {
                if (cell.row() == r) {
                    top = Float.isNaN(top) ? cell.top() : Math.min(top, cell.top());
                }
            }
            out[r] = Float.isNaN(top) ? out[r - 1] : top;
        }
        out[rows] = found.bottom();
        for (int r = 1; r <= rows; r++) {
            if (!(out[r] >= out[r - 1])) {
                out[r] = out[r - 1];
            }
        }
        return out;
    }

    private static int firstCol(List<TableDetection.FoundCell> cells) {
        int first = Integer.MAX_VALUE;
        for (TableDetection.FoundCell cell : cells) {
            if (!cell.text().isBlank()) {
                first = Math.min(first, cell.col());
            }
        }
        return first == Integer.MAX_VALUE ? -1 : first;
    }

    private static boolean allBlank(List<Integer> row, List<TableDetection.FoundCell> cells) {
        for (int i : row) {
            if (!cells.get(i).text().isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static float topOf(List<Integer> row, List<TableDetection.FoundCell> cells) {
        float top = Float.MAX_VALUE;
        for (int i : row) {
            top = Math.min(top, cells.get(i).top());
        }
        return top == Float.MAX_VALUE ? 0 : top;
    }

    private static float bottomOf(List<Integer> row, List<TableDetection.FoundCell> cells) {
        float bottom = -Float.MAX_VALUE;
        for (int i : row) {
            bottom = Math.max(bottom, cells.get(i).bottom());
        }
        return bottom == -Float.MAX_VALUE ? 0 : bottom;
    }
}
