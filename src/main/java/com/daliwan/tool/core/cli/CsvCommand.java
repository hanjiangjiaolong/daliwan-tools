package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.CsvToXlsxConverter;
import com.daliwan.tool.core.doc.CsvToPdfConverter;
import com.daliwan.tool.core.ipc.InstanceBridge;
import com.daliwan.tool.util.FileNames;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 右键菜单：{@code 大力丸.exe --csv-to-xlsx "D:\导出.csv"}。
 *
 * <p>与另外几条右键命令同构——不走 JavaFX、主窗口开着就并到那个实例、
 * 转完弹同一张结果卡片。一个 CSV 两个去向：转 Excel（修编码、长数字这些
 * CSV 的老毛病）与转 PDF（自绘表格，见 {@link CsvToPdfConverter}）。
 *
 * <p>输出与源文件同目录同名，重名不覆盖（{@code FileNames.uniqueTarget}）。
 * 日志与其它右键命令共用 {@code ~/.daliwan/convert.log}。
 */
public final class CsvCommand {

    public static final String XLSX_FLAG = "--csv-to-xlsx";
    public static final String PDF_FLAG = "--csv-to-pdf";

    private static final List<String> FLAGS = List.of(XLSX_FLAG, PDF_FLAG);

    private static final Path LOG_FILE = Path.of(
            System.getProperty("user.home"), ".daliwan", "convert.log");

    private CsvCommand() {
    }

    /** 命令行里是否包含 CSV 转换的开关。 */
    public static boolean matches(String[] args) {
        return flagOf(args) != null;
    }

    /** 命令行里的第一个 CSV 开关；没有则返回 null。 */
    public static String flagOf(String[] args) {
        if (args == null) {
            return null;
        }
        for (String argument : args) {
            if (FLAGS.contains(argument)) {
                return argument;
            }
        }
        return null;
    }

    /** 执行一次右键菜单转换，结束后不返回 JavaFX。 */
    public static void run(String[] args) {
        String flag = flagOf(args);
        if (flag == null) {
            PdfResultDialog.show(List.of(), "没有收到要转换的 CSV");
            return;
        }
        List<Path> files = PdfCommand.collect(args);
        if (files.isEmpty()) {
            PdfResultDialog.show(List.of(), "没有收到要转换的 CSV");
            return;
        }
        // 主窗口开着时只借用它的进程，本体该干什么还干什么，界面不动
        if (InstanceBridge.forward(flag, files)) {
            log("[delegate] " + files.size() + " 个文件交给已运行的实例（后台转 " + flag + "）");
            return;
        }
        convert(files, flag);
    }

    /**
     * 已运行的实例收到请求时调用：开一条后台线程转完再弹卡片，立刻返回。
     *
     * <p>必须在调用线程之外执行——监听线程要马上回去接下一个连接，
     * 否则多选文件时后面的请求会连不上。
     */
    public static void convertAsync(InstanceBridge.Request request) {
        if (request == null || request.files() == null || request.files().isEmpty()) {
            return;
        }
        String flag = request.flag();
        List<Path> files = request.files();
        Thread worker = new Thread(() -> convert(files, flag), "csv-convert");
        worker.setDaemon(true);
        worker.start();
    }

    /** 逐个文件转换并弹一张结果卡片；某个文件失败不影响其余文件。 */
    private static void convert(List<Path> files, String flag) {
        List<PdfCommand.Outcome> outcomes = new ArrayList<>(files.size());
        for (Path file : files) {
            long startedAt = System.currentTimeMillis();
            try {
                if (!Files.isRegularFile(file)) {
                    throw new IllegalStateException("文件不存在或已被移动");
                }
                if (!isSupported(file)) {
                    throw new IllegalStateException("只支持 .csv 文件");
                }
                Path output = targetOf(file, flag);
                if (XLSX_FLAG.equals(flag)) {
                    CsvToXlsxConverter.convert(file, output);
                } else {
                    CsvToPdfConverter.convert(file, output);
                }
                outcomes.add(new PdfCommand.Outcome(file, output, null));
                log("[ok] " + file + " -> " + output + " (" + flag + ", "
                        + (System.currentTimeMillis() - startedAt) + " ms)");
            } catch (Exception e) {
                // 不限定异常类型：右键路径不能让异常冒到线程顶端——那样用户什么提示也看不到
                String message = e.getMessage() == null || e.getMessage().isBlank()
                        ? e.getClass().getSimpleName()
                        : e.getMessage();
                outcomes.add(new PdfCommand.Outcome(file, null, message));
                log("[fail] " + file + " : " + message.replace('\n', ' '));
            }
        }
        PdfResultDialog.show(outcomes, null);
    }

    /** 右键菜单挂在哪些扩展名上。 */
    public static List<String> extensions() {
        return List.of(".csv");
    }

    private static boolean isSupported(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        return name.endsWith(".csv");
    }

    /**
     * 输出路径：同目录、同名、换扩展名；重名自动加序号，绝不覆盖。
     *
     * <p>包级可见是为了单元测试——命名规则比重转换更容易出错（大小写、没有扩展名、
     * 已经有同名文件）。
     */
    static Path targetOf(Path source, String flag) {
        Path absolute = source.toAbsolutePath();
        Path directory = absolute.getParent();
        String base = FileNames.baseName(absolute.getFileName().toString());
        String extension = PDF_FLAG.equals(flag) ? ".pdf" : ".xlsx";
        return FileNames.uniqueTarget(directory, base + extension);
    }

    /** 追加一行日志；超过上限先裁剪，避免无限制增长。 */
    private static synchronized void log(String line) {
        CommandLog.append(LOG_FILE, line);
    }
}
