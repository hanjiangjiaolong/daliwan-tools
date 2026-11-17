package com.daliwan.tool.core.doc;

import com.daliwan.tool.core.CsvTable;
import org.apache.fontbox.ttf.TrueTypeCollection;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV → PDF：自己画表格，不走「Excel 兼容渲染」那条路。
 *
 * <p>Stirling 的 CSV→PDF 是把表格当普通文本排出来——没有边框、表头不加粗、
 * 列不对齐、分页不重复表头，两行数据也要占一整页。CSV 是数据不是文书，
 * 排版规则应该像 Excel 的打印视图：表头加粗带底色、每列按内容定宽、
 * 放不下的换行、一页满了换页并重复表头。这些都是几十行绘制代码的事，
 * 却是把「能看」变成「能交」的距离。
 *
 * <p>中文字体直接用系统的微软雅黑（Windows 恒有），子集内嵌进 PDF——
 * 换台机器打开不会变成方框。找不到雅黑时退黑体、宋体，都没有才报错。
 *
 * <p>排版规则：
 * <ul>
 *   <li>A4 纵向起步；列宽总和在纵向放不下时换横向，再放不下按比例压缩列宽；</li>
 *   <li>列宽取该列最宽内容，上限 {@value #MAX_COLUMN_WIDTH}pt——单列再长也不许把表撑爆；</li>
 *   <li>单元格文本自动折行（中文逐字断、英文按词断），一个单元格最多
 *       {@value #MAX_CELL_LINES} 行，超出截断补省略号，避免一行数据占半页；</li>
 *   <li>表头每页重复。</li>
 * </ul>
 */
public final class CsvToPdfConverter {

    /** 正文与表头字号（pt）。 */
    private static final float BODY_FONT_SIZE = 9.5f;
    private static final float HEAD_FONT_SIZE = 10f;

    /** 单元格内边距（pt）。 */
    private static final float CELL_PADDING_X = 4f;
    private static final float CELL_PADDING_Y = 3f;

    /** 行距系数：字号 × 1.35 是雅黑看着不挤的经验值。 */
    private static final float LINE_HEIGHT_FACTOR = 1.35f;

    /** 页边距（pt）。 */
    private static final float MARGIN = 36f;

    /** 单列宽度上限（pt）：内容再长也压到这个值以内，靠折行消化。 */
    private static final float MAX_COLUMN_WIDTH = 240f;
    /** 压缩列宽时的下限（pt）：再窄就开始吞字了，宁可超出纸面也不压过它。 */
    private static final float MIN_COLUMN_WIDTH = 36f;
    /** 单个单元格最多几行，超出截断。 */
    private static final int MAX_CELL_LINES = 8;

    /** 表头底色：浅灰，接近 Excel 打印样式。 */
    private static final float[] HEAD_BACKGROUND = {0.91f, 0.91f, 0.91f};
    /** 网格线颜色。 */
    private static final float[] GRID_COLOR = {0.72f, 0.72f, 0.72f};

    private CsvToPdfConverter() {
    }

    /**
     * 转换。
     *
     * @throws IOException              读 CSV、找字体或写 PDF 失败
     * @throws IllegalArgumentException CSV 内容为空
     */
    public static void convert(Path source, Path target) throws IOException {
        CsvTable.Table table = CsvTable.read(source);
        if (table == null) {
            throw new IllegalArgumentException("CSV 文件是空的，没有可转换的数据");
        }
        try (PDDocument document = new PDDocument()) {
            PdfFonts fonts = PdfFonts.load(document);
            try {
                Layout layout = Layout.measure(table, fonts);
                new Renderer(document, table, fonts, layout).render();
                document.save(target.toFile());
            } finally {
                // 子集内嵌发生在 save，字体数据要活到那一刻；之后就可以关了
                fonts.close();
            }
        }
    }

    // ---------------------------------------------------------------- 字体

    /** PDF 用的两套字体：正文与表头（加粗）。 */
    private static final class PdfFonts {

        private final PDFont body;
        private final PDFont head;
        /** 字体数据的来源；子集内嵌发生在 save 时，得活到那一刻，之后统一关。 */
        private final List<TrueTypeCollection> sources;

        private PdfFonts(PDFont body, PDFont head, List<TrueTypeCollection> sources) {
            this.body = body;
            this.head = head;
            this.sources = sources;
        }

        PDFont body() {
            return body;
        }

        PDFont head() {
            return head;
        }

        /**
         * 测字符串宽度（pt）。
         *
         * <p>字体里没有的字形（emoji、生僻符号）会让 PDFBox 直接抛异常，
         * 这里退回按字符数估宽——排版可能略松，但转换不会中断。
         */
        float width(PDFont font, String text, float size) throws IOException {
            try {
                return font.getStringWidth(text) / 1000f * size;
            } catch (IllegalArgumentException missingGlyph) {
                return text.length() * size;
            }
        }

        /** 写一段文本；字形缺失时降级成 ASCII，宁可丢符号也不让整次转换失败。 */
        void show(PDPageContentStream content, PDFont font, float size, String text)
                throws IOException {
            try {
                content.showText(text);
            } catch (IllegalArgumentException missingGlyph) {
                content.showText(text.replaceAll("[^\\x20-\\x7E]", "?"));
            }
        }

        static PdfFonts load(PDDocument document) throws IOException {
            File directory = new File("C:\\Windows\\Fonts");
            List<TrueTypeCollection> sources = new ArrayList<>();
            PDFont body = loadFirst(document, directory, sources,
                    "msyh.ttc", "MicrosoftYaHei", "simhei.ttf", "simhei", "simsun.ttc", "SimSun");
            PDFont head = loadFirst(document, directory, sources,
                    "msyhbd.ttc", "MicrosoftYaHei-Bold", "msyh.ttc", "MicrosoftYaHei",
                    "simhei.ttf", "simhei", "simsun.ttc", "SimSun");
            return new PdfFonts(body, head, sources);
        }

        /** save 完成后调用：字体子集已经写进 PDF，原始数据不再需要。 */
        void close() {
            for (TrueTypeCollection collection : sources) {
                try {
                    collection.close();
                } catch (IOException ignored) {
                    // 关不掉也只是泄漏一个内存缓冲
                }
            }
        }

        /**
         * 按顺序尝试加载字体文件。
         *
         * <p>{@code names} 是「文件名, 字体名」成对的候选序列：先找文件，
         * 再在文件里找名字匹配的字体（ttc 一个文件里有多套）。全落空就抛异常。
         *
         * <p>字体文件先整个读进内存再交给 fontbox：ttc 的句柄要活到 save，
         * 内存缓冲没有占用文件句柄的问题，读写都稳。
         */
        private static PDFont loadFirst(PDDocument document, File directory,
                                        List<TrueTypeCollection> sources,
                                        String... names) throws IOException {
            IOException lastError = null;
            for (int i = 0; i + 1 < names.length; i += 2) {
                File file = new File(directory, names[i]);
                if (!file.isFile()) {
                    continue;
                }
                try {
                    byte[] data = java.nio.file.Files.readAllBytes(file.toPath());
                    if (names[i].toLowerCase().endsWith(".ttc")) {
                        TrueTypeCollection collection =
                                new TrueTypeCollection(new java.io.ByteArrayInputStream(data));
                        sources.add(collection);
                        List<TrueTypeFont> fonts = new ArrayList<>();
                        collection.processAllFonts(fonts::add);
                        TrueTypeFont picked = pickFont(fonts, names[i + 1]);
                        if (picked != null) {
                            return PDType0Font.load(document, picked, true);
                        }
                    } else {
                        return PDType0Font.load(document,
                                new java.io.ByteArrayInputStream(data), true);
                    }
                } catch (IOException e) {
                    lastError = e;
                }
            }
            throw new IOException("系统中找不到可用的中文字体（试过微软雅黑 / 黑体 / 宋体）",
                    lastError);
        }

        /** 按名字找字体（ttc 里有多套），找不到就取第一套。 */
        private static TrueTypeFont pickFont(List<TrueTypeFont> fonts, String preferred) {
            for (TrueTypeFont font : fonts) {
                try {
                    if (font.getName() != null && font.getName().equalsIgnoreCase(preferred)) {
                        return font;
                    }
                } catch (IOException ignored) {
                    // 名字读不出来就不匹配它
                }
            }
            return fonts.isEmpty() ? null : fonts.get(0);
        }
    }

    // ---------------------------------------------------------------- 版面

    /** 一次测量的结果：纸张方向与每列宽。 */
    private record Layout(PDRectangle pageSize, float[] columnWidths) {

        /**
         * 定方向、定列宽。
         *
         * <p>列宽 = 各列最宽内容夹在上下限之间；纵向装不下换横向，
         * 横向也装不下才按比例压缩（不小于 {@value #MIN_COLUMN_WIDTH}pt）。
         */
        static Layout measure(CsvTable.Table table, PdfFonts fonts) throws IOException {
            int columns = table.columns().size();
            float[] natural = new float[columns];
            for (int i = 0; i < columns; i++) {
                float widest = fonts.width(fonts.head(), table.columns().get(i), HEAD_FONT_SIZE);
                for (List<String> row : table.rows()) {
                    widest = Math.max(widest, widestCellText(fonts, row, i));
                }
                natural[i] = Math.max(Math.min(widest + CELL_PADDING_X * 2, MAX_COLUMN_WIDTH),
                        MIN_COLUMN_WIDTH);
            }

            PDRectangle portrait = PDRectangle.A4;
            boolean landscape = totalWidth(natural) > portrait.getWidth() - MARGIN * 2;
            PDRectangle page = landscape
                    ? new PDRectangle(portrait.getHeight(), portrait.getWidth())
                    : portrait;
            float usable = page.getWidth() - MARGIN * 2;

            float[] widths = natural;
            if (totalWidth(natural) > usable) {
                widths = squeeze(natural, usable);
            }
            return new Layout(page, widths);
        }

        private static float widestCellText(PdfFonts fonts, List<String> row, int index)
                throws IOException {
            float widest = 0;
            String cell = index < row.size() && row.get(index) != null ? row.get(index) : "";
            for (String line : cell.replace('\t', ' ').split("\n", -1)) {
                float width = fonts.width(fonts.body(), line, BODY_FONT_SIZE);
                if (width > widest) {
                    widest = width;
                }
            }
            return widest;
        }

        private static float totalWidth(float[] widths) {
            float total = 0;
            for (float width : widths) {
                total += width;
            }
            return total;
        }

        /**
         * 等比压缩到可用宽度：超出配额越多的列让得越多，谁也不低于下限。
         *
         * <p>全部列都已压到下限还放不下时原样返回——纸就那么宽，
         * 超出部分交给居中偏移去裁，不无限压字号。
         */
        private static float[] squeeze(float[] natural, float usable) {
            float over = totalWidth(natural) - usable;
            float spare = 0;
            for (float width : natural) {
                spare += width - MIN_COLUMN_WIDTH;
            }
            if (spare <= 0) {
                return natural;
            }
            float ratio = Math.min(1f, over / spare);
            float[] widths = new float[natural.length];
            for (int i = 0; i < widths.length; i++) {
                widths[i] = natural[i] - (natural[i] - MIN_COLUMN_WIDTH) * ratio;
            }
            return widths;
        }
    }

    // ---------------------------------------------------------------- 绘制

    /** 逐页画表格的游标状态：一页纸、一支笔、一个 y 指针。 */
    private static final class Renderer {
        private final PDDocument document;
        private final CsvTable.Table table;
        private final PdfFonts fonts;
        private final Layout layout;
        private final int columns;
        private final float left;

        private final String[][] headerLines;
        private final List<String[][]> rowLines;

        private PDPageContentStream content;
        private float cursorY;

        Renderer(PDDocument document, CsvTable.Table table, PdfFonts fonts, Layout layout)
                throws IOException {
            this.document = document;
            this.table = table;
            this.fonts = fonts;
            this.layout = layout;
            this.columns = Math.min(table.columns().size(), layout.columnWidths().length);

            float tableWidth = 0;
            for (float width : layout.columnWidths()) {
                tableWidth += width;
            }
            float freeSpace = layout.pageSize().getWidth() - MARGIN * 2 - tableWidth;
            this.left = MARGIN + Math.max(0, freeSpace / 2);

            // 每个单元格先折好行：绘制与分页只看行数，不再测量
            this.headerLines = wrapRow(table.columns(), HEAD_FONT_SIZE);
            this.rowLines = new ArrayList<>(table.rows().size());
            for (List<String> row : table.rows()) {
                rowLines.add(wrapRow(padRow(row), BODY_FONT_SIZE));
            }
        }

        /** 一行折好后的每列行数组；列数不足补空。 */
        private String[][] wrapRow(List<String> cells, float size) throws IOException {
            String[][] lines = new String[columns][];
            for (int i = 0; i < columns; i++) {
                String cell = i < cells.size() && cells.get(i) != null ? cells.get(i) : "";
                lines[i] = wrap(cell, layout.columnWidths()[i] - CELL_PADDING_X * 2,
                        fonts, size).toArray(new String[0]);
            }
            return lines;
        }

        private List<String> padRow(List<String> row) {
            List<String> cells = new ArrayList<>(row);
            while (cells.size() < columns) {
                cells.add("");
            }
            return cells;
        }

        void render() throws IOException {
            try {
                newPage();
                drawHeaderRow();
                for (String[][] cells : rowLines) {
                    float rowHeight = CELL_PADDING_Y * 2
                            + maxLines(cells) * BODY_FONT_SIZE * LINE_HEIGHT_FACTOR;
                    if (cursorY - rowHeight < MARGIN) {
                        newPage();
                        drawHeaderRow();
                    }
                    drawBodyRow(cells, rowHeight);
                }
            } finally {
                // 内容流不关，保存出来的 PDF 是损坏的
                if (content != null) {
                    content.close();
                    content = null;
                }
            }
        }

        /** 开新页：关旧流、建新页与新流，指针回到页顶。 */
        private void newPage() throws IOException {
            if (content != null) {
                content.close();
            }
            PDPage page = new PDPage(layout.pageSize());
            document.addPage(page);
            content = new PDPageContentStream(document, page);
            cursorY = layout.pageSize().getHeight() - MARGIN;
        }

        private void drawHeaderRow() throws IOException {
            float lineHeight = HEAD_FONT_SIZE * LINE_HEIGHT_FACTOR;
            // 行数取各列折行的最大值，别拿列数当行数——那会把表头撑出十行高
            float rowHeight = CELL_PADDING_Y * 2 + maxLines(headerLines) * lineHeight;
            float y = cursorY;
            content.setNonStrokingColor(HEAD_BACKGROUND[0], HEAD_BACKGROUND[1],
                    HEAD_BACKGROUND[2]);
            content.addRect(left, y - rowHeight, totalWidth(), rowHeight);
            content.fill();
            // 铺完底色必须把画笔颜色调回黑，否则后面所有文字都跟着底色走
            content.setNonStrokingColor(0f, 0f, 0f);
            drawCells(headerLines, y, rowHeight, lineHeight, fonts.head(), HEAD_FONT_SIZE);
            cursorY = y - rowHeight;
        }

        private void drawBodyRow(String[][] cells, float rowHeight) throws IOException {
            float lineHeight = BODY_FONT_SIZE * LINE_HEIGHT_FACTOR;
            float y = cursorY;
            drawCells(cells, y, rowHeight, lineHeight, fonts.body(), BODY_FONT_SIZE);
            cursorY = y - rowHeight;
        }

        /** 画一行的网格与文字；底色由调用方（仅表头）提前铺。 */
        private void drawCells(String[][] cells, float y, float rowHeight, float lineHeight,
                               PDFont font, float size) throws IOException {
            content.setStrokingColor(GRID_COLOR[0], GRID_COLOR[1], GRID_COLOR[2]);
            content.setLineWidth(0.5f);
            float x = left;
            for (int i = 0; i < columns; i++) {
                float width = layout.columnWidths()[i];
                content.addRect(x, y - rowHeight, width, rowHeight);
                content.stroke();

                String[] lines = cells[i];
                float textY = y - CELL_PADDING_Y - size;
                for (String line : lines) {
                    if (!line.isEmpty()) {
                        content.beginText();
                        content.setFont(font, size);
                        content.newLineAtOffset(x + CELL_PADDING_X, textY);
                        fonts.show(content, font, size, line);
                        content.endText();
                    }
                    textY -= lineHeight;
                }
                x += width;
            }
        }

        private float totalWidth() {
            float total = 0;
            for (float width : layout.columnWidths()) {
                total += width;
            }
            return total;
        }
    }

    private static int maxLines(String[][] cells) {
        int lines = 1;
        for (String[] cell : cells) {
            lines = Math.max(lines, cell.length);
        }
        return lines;
    }

    // ---------------------------------------------------------------- 折行

    /**
     * 把单元格文本折成若干行，总行数超过 {@value #MAX_CELL_LINES} 行就截断补省略号。
     *
     * <p>断行规则：中文等全角字符逐字断；连续的西文/数字凑成一个「词」，
     * 词内不断（宽度实在放不下才硬拆）。单元格里的换行符原样生效——
     * 引号字段里的多行内容就该多行展示。
     */
    static List<String> wrap(String text, float maxWidth, PdfFonts fonts, float size)
            throws IOException {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            result.add("");
            return result;
        }
        for (String paragraph : text.replace('\t', ' ').split("\n", -1)) {
            wrapParagraph(paragraph, maxWidth, fonts, size, result);
        }
        // 纯空内容的单元格补一行，绘制时跳过空行
        if (result.isEmpty()) {
            result.add("");
        }
        if (result.size() > MAX_CELL_LINES) {
            result.subList(MAX_CELL_LINES - 1, result.size()).clear();
            String last = result.get(MAX_CELL_LINES - 2);
            if (last != null && !last.isEmpty()) {
                result.set(MAX_CELL_LINES - 2, truncate(last, maxWidth, fonts, size));
            }
        }
        return result;
    }

    private static void wrapParagraph(String text, float maxWidth, PdfFonts fonts, float size,
                                      List<String> out) throws IOException {
        if (text.isEmpty()) {
            // 段落之间的空行也要占位
            out.add("");
            return;
        }
        StringBuilder line = new StringBuilder();
        StringBuilder token = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            boolean wide = isWideChar(c);
            token.append(c);
            i++;
            // 西文单词一直吃到空格或宽字符为止
            if (!wide && c != ' ' && i < text.length()
                    && !isWideChar(text.charAt(i)) && text.charAt(i) != ' ') {
                continue;
            }
            float lineWidth = fonts.width(fonts.body(), line.toString(), size);
            float tokenWidth = fonts.width(fonts.body(), token.toString(), size);
            if (lineWidth + tokenWidth <= maxWidth) {
                line.append(token);
                token.setLength(0);
                continue;
            }
            if (line.isEmpty()) {
                // 单个词比列还宽：硬拆
                appendHardBroken(token, maxWidth, fonts, size, out, line);
            } else {
                out.add(line.toString());
                line.setLength(0);
                if (tokenWidth <= maxWidth) {
                    line.append(token);
                } else {
                    appendHardBroken(token, maxWidth, fonts, size, out, line);
                }
            }
            token.setLength(0);
        }
        if (!token.isEmpty()) {
            float lineWidth = fonts.width(fonts.body(), line.toString(), size);
            float tokenWidth = fonts.width(fonts.body(), token.toString(), size);
            if (lineWidth + tokenWidth <= maxWidth) {
                line.append(token);
            } else {
                out.add(line.toString());
                line.setLength(0);
                appendHardBroken(token, maxWidth, fonts, size, out, line);
            }
        }
        if (!line.isEmpty() || out.isEmpty()) {
            out.add(line.toString());
        }
    }

    /** 单词超宽时的逐字硬拆：拆完的最后一段留在 {@code line} 里继续排。 */
    private static void appendHardBroken(StringBuilder token, float maxWidth, PdfFonts fonts,
                                         float size, List<String> out, StringBuilder line)
            throws IOException {
        for (int k = 0; k < token.length(); k++) {
            char c = token.charAt(k);
            String candidate = line + Character.toString(c);
            if (!line.isEmpty()
                    && fonts.width(fonts.body(), candidate, size) > maxWidth) {
                out.add(line.toString());
                line.setLength(0);
            }
            line.append(c);
        }
    }

    /** 行尾截断：放下省略号后还放不下的字符丢弃。 */
    private static String truncate(String text, float maxWidth, PdfFonts fonts, float size)
            throws IOException {
        StringBuilder out = new StringBuilder(text).append("…");
        while (out.length() > 1
                && fonts.width(fonts.body(), out.toString(), size) > maxWidth) {
            out.deleteCharAt(out.length() - 2);
        }
        return out.toString();
    }

    private static boolean isWideChar(char c) {
        return (c >= '\u1100' && c <= '\u115F')
                || (c >= '\u2E80' && c <= '\uA4CF')
                || (c >= '\uAC00' && c <= '\uD7A3')
                || (c >= '\uF900' && c <= '\uFAFF')
                || (c >= '\uFE30' && c <= '\uFE6F')
                || (c >= '\uFF00' && c <= '\uFF60')
                || (c >= '\uFFE0' && c <= '\uFFE6');
    }
}
