package com.daliwan.tool.core.doc;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import stirling.software.officeconvert.extract.PageData;
import stirling.software.officeconvert.extract.PageReader;
import stirling.software.officeconvert.layout.DocStats;
import stirling.software.officeconvert.layout.Line;
import stirling.software.officeconvert.layout.LineBuilder;
import stirling.software.officeconvert.layout.OcrText;
import stirling.software.officeconvert.layout.PageAnalyzer;
import stirling.software.officeconvert.layout.PageLayout;
import stirling.software.officeconvert.layout.Word;
import stirling.software.officeconvert.sheet.ConventionEvidence;
import stirling.software.officeconvert.sheet.MirroredSheets;
import stirling.software.officeconvert.sheet.SheetBuilder;
import stirling.software.officeconvert.sheet.WorkbookSink;
import stirling.software.officeconvert.xlsx.XlsxWriter;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * PDF → xlsx 的重建器。
 *
 * <p>和 {@link PdfToOfficeConverter} 走的是同一套 Stirling 引擎，区别在于
 * <b>在引擎的几个接缝处各加了一层处理</b>，而表格识别本身一行没改：
 *
 * <ol>
 *   <li>读页之后先过 {@link WatermarkFilter}，把背景水印的字形挖掉，
 *       否则一个格子一个孤立的字；</li>
 *   <li>版面分析之后过 {@link TableRowMerger}，把「一个格子的文字折成多行」
 *       并按列拆散的行并回一条记录（含跨页）；</li>
 *   <li>写盘时套一层 {@link GuardedSink}，用 {@link TypedCellGuard} 把
 *       版本号、带前导零的编码从数值改回文本，避免 {@code 1.10} 变 {@code 1.1}。</li>
 * </ol>
 *
 * <p>为什么不直接调 {@code PdfToXlsx.convert}：它的入口是整份文档，
 * 中间层 {@code PageData} / {@code PageLayout} 不对外暴露，没有插钩子的地方。
 * 而 {@code PageReader} / {@code PageAnalyzer} / {@code SheetBuilder} /
 * {@code XlsxWriter} 都是 public 的，自己串起来即可。
 *
 * <p>整个流程读三遍文件：第一遍只收集字形判水印（不解析图形，便宜），
 * 第二遍用过滤后的字形重算文档级统计（正文字号、行距、页眉页脚），
 * 第三遍才带图形做逐页分析。三遍是为了让统计量不受水印影响 ——
 * 拿脏数据算出来的「正文字号」会把行距和字号判断一起带偏。跨页续行要知道
 * 下一页长什么样，所以写盘延后一页。
 */
public final class XlsxRebuilder {

    /** 工作表怎么分。 */
    public enum Mode {
        /** 整篇一张表，跨页表格自动续上（默认）。 */
        DOCUMENT,
        /** 每页一张表。 */
        PAGE,
        /** 每个识别到的表格一张表，表格外的文字会丢弃。 */
        TABLE
    }

    /**
     * 转换参数。
     *
     * @param mode             分表方式
     * @param typedValues      是否把数字/日期转成真正的数值。开着也会经过
     *                         {@link TypedCellGuard} 复核，版本号、带前导零的编码
     *                         仍留在文本里
     * @param splitLargeTables 一页里有多个大表时是否拆成多张工作表
     * @param mergeWrappedRows 是否把「一个单元格的文字被折成多行」还原成一行
     */
    public record Settings(Mode mode, boolean typedValues, boolean splitLargeTables, boolean mergeWrappedRows) {

        public static Settings defaults() {
            return new Settings(Mode.DOCUMENT, true, false, true);
        }
    }

    /**
     * 转换结果。
     *
     * @param pages          页数
     * @param watermarkSizes 被判为水印并剔除的字号，空表示没发现水印
     * @param removedChars   剔除的字符数
     * @param totalChars     全文参与统计的字符数
     * @param mergedRows     被并回上一行的折行行数
     */
    public record Outcome(int pages, List<Float> watermarkSizes, int removedChars, int totalChars, int mergedRows) {

        public Outcome {
            watermarkSizes = List.copyOf(watermarkSizes);
        }

        /** 是否真的滤掉了水印。 */
        public boolean filtered() {
            return !watermarkSizes.isEmpty();
        }

        /** 是否合并过折行。 */
        public boolean merged() {
            return mergedRows > 0;
        }
    }

    private XlsxRebuilder() {
    }

    /**
     * 转一份 PDF。
     *
     * @param pdf      源文件
     * @param output   目标 xlsx，调用方保证不覆盖已有文件
     * @param settings 参数
     */
    public static Outcome convert(Path pdf, Path output, Settings settings) throws IOException {
        Settings effective = settings == null ? Settings.defaults() : settings;
        Path part = Files.createTempFile(
                output.toAbsolutePath().getParent(), ".xlsx-rebuild-", ".part");
        try {
            Outcome outcome;
            try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
                outcome = write(doc, part, effective);
            }
            Files.move(part, output);
            return outcome;
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private static Outcome write(PDDocument doc, Path target, Settings settings) throws IOException {
        int total = doc.getNumberOfPages();
        if (total == 0) {
            throw new IOException("这份 PDF 没有页面");
        }
        PageReader reader = new PageReader(doc);

        // 第一遍：只统计字号档判水印。不保留字形、不解析图形，内存与页数无关。
        WatermarkFilter.Counter counter = new WatermarkFilter.Counter();
        reader.read(0, total - 1, false, page -> page.glyphs().forEach(counter::add));
        WatermarkFilter.Verdict verdict = counter.verdict();

        // 第二遍：用干净字形重算文档级统计，避免水印把正文字号带偏。
        DocStats stats = new DocStats();
        ConventionEvidence evidence = new ConventionEvidence();
        reader.read(0, total - 1, false, page -> {
            PageData clean = WatermarkFilter.strip(page, verdict);
            List<Line> lines = LineBuilder.build(OcrText.pageGlyphs(clean));
            stats.add(clean, lines);
            for (Line line : lines) {
                for (Word word : line.words) {
                    evidence.add(word.text);
                }
            }
        });
        stats.finish(total);

        // 第三遍：带图形做版面分析与写盘（表格线要靠图形信息）。
        SheetBuilder.Settings sheetSettings = new SheetBuilder.Settings(
                split(settings.mode()), settings.splitLargeTables(), settings.typedValues(),
                stats.autoHyphenated());
        int[] merged = {0};
        try (OutputStream stream = Files.newOutputStream(target);
             WorkbookSink sink = new GuardedSink(new XlsxWriter(stream), settings.typedValues())) {
            SheetBuilder builder = new SheetBuilder(
                    new MirroredSheets(sink, stats.scripts.rightToLeft()),
                    stats, evidence.conventions(), sheetSettings, total);
            PageAnalyzer analyzer = new PageAnalyzer(stats, true);
            // 跨页续行要把上一页的表格留到下一页才知道怎么接，所以写盘延后一页。
            PageLayout[] pending = {null};
            reader.read(0, total - 1, true, page -> {
                PageData clean = WatermarkFilter.strip(page, verdict);
                PageLayout layout = analyzer.analyze(clean);
                if (!settings.mergeWrappedRows()) {
                    builder.page(layout);
                    return;
                }
                TableRowMerger.Result rowMerge = TableRowMerger.merge(layout);
                merged[0] += rowMerge.mergedRows();
                layout = rowMerge.layout();
                if (pending[0] == null) {
                    pending[0] = layout;
                    return;
                }
                TableRowMerger.Chain chain = TableRowMerger.chain(pending[0], layout);
                merged[0] += chain.mergedRows();
                builder.page(chain.previous());
                pending[0] = chain.current();
            });
            if (pending[0] != null) {
                builder.page(pending[0]);
            }
            PDDocumentInformation info = doc.getDocumentInformation();
            builder.finish(info == null ? null : info.getTitle(), info == null ? null : info.getAuthor());
        }
        return new Outcome(total, verdict.sizes(), verdict.removedChars(), verdict.totalChars(), merged[0]);
    }

    private static SheetBuilder.Split split(Mode mode) {
        if (mode == null) {
            return SheetBuilder.Split.SINGLE;
        }
        return switch (mode) {
            case PAGE -> SheetBuilder.Split.PAGE;
            case TABLE -> SheetBuilder.Split.TABLE;
            case DOCUMENT -> SheetBuilder.Split.SINGLE;
        };
    }
}
