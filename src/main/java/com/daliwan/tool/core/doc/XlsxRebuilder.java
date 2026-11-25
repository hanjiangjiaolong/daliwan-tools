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
 * <p>和 {@link PdfToOfficeConverter} 走的是同一套 Stirling 引擎，区别只在于
 * <b>在喂给引擎之前先剥掉水印</b>：{@code PageReader} 读出的一页会先过
 * {@link WatermarkFilter}，再交给 {@code PageAnalyzer} 做版面分析、
 * {@code SheetBuilder} 写成单元格。表格识别、列宽、合并区、表头冻结这些
 * 全部复用上游实现，这里只补水印这一层，所以不会引入另一套识别规则。
 *
 * <p>为什么不直接调 {@code PdfToXlsx.convert}：它的入口是整份文档，
 * 中间层 {@code PageData} 不对外暴露，没有插过滤钩子的地方。而
 * {@code PageReader} / {@code PageAnalyzer} / {@code SheetBuilder} /
 * {@code XlsxWriter} 都是 public 的，自己串起来即可。
 *
 * <p>整个流程读三遍文件：第一遍只收集字形判水印（不解析图形，便宜），
 * 第二遍用过滤后的字形重算文档级统计（正文字号、行距、页眉页脚），
 * 第三遍才带图形做逐页分析。三遍是为了让统计量不受水印影响 ——
 * 拿脏数据算出来的「正文字号」会把行距和字号判断一起带偏。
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
     * @param mode            分表方式
     * @param typedValues     是否把数字/日期转成真正的数值（会吃掉 {@code 1.10} 的末位）
     * @param splitLargeTables 一页里有多个大表时是否拆成多张工作表
     */
    public record Settings(Mode mode, boolean typedValues, boolean splitLargeTables) {

        public static Settings defaults() {
            return new Settings(Mode.DOCUMENT, true, false);
        }
    }

    /**
     * 转换结果。
     *
     * @param pages          页数
     * @param watermarkSizes 被判为水印并剔除的字号，空表示没发现水印
     * @param removedChars   剔除的字符数
     * @param totalChars     全文参与统计的字符数
     */
    public record Outcome(int pages, List<Float> watermarkSizes, int removedChars, int totalChars) {

        public Outcome {
            watermarkSizes = List.copyOf(watermarkSizes);
        }

        /** 是否真的滤掉了水印。 */
        public boolean filtered() {
            return !watermarkSizes.isEmpty();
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
        try (OutputStream stream = Files.newOutputStream(target);
             WorkbookSink sink = new XlsxWriter(stream)) {
            SheetBuilder builder = new SheetBuilder(
                    new MirroredSheets(sink, stats.scripts.rightToLeft()),
                    stats, evidence.conventions(), sheetSettings, total);
            PageAnalyzer analyzer = new PageAnalyzer(stats, true);
            reader.read(0, total - 1, true, page -> {
                PageData clean = WatermarkFilter.strip(page, verdict);
                builder.page(analyzer.analyze(clean));
            });
            PDDocumentInformation info = doc.getDocumentInformation();
            builder.finish(info == null ? null : info.getTitle(), info == null ? null : info.getAuthor());
        }
        return new Outcome(total, verdict.sizes(), verdict.removedChars(), verdict.totalChars());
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
