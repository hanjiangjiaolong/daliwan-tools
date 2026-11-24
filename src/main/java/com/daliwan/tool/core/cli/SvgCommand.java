package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.SvgToIcoConverter;
import com.daliwan.tool.core.ipc.InstanceBridge;
import com.daliwan.tool.util.FileNames;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 右键菜单：{@code 大力丸.exe --svg-to-ico "D:\icons\logo.svg"}。
 *
 * <p>与另外几条右键命令同构——不走 JavaFX、主窗口开着就并到那个实例、
 * 转完弹同一张结果卡片。一份 SVG 只产出一个 {@code .ico}，里面自带七档尺寸，
 * 所以菜单上只有「转 ICO」一项，平铺即可，不用收二级。
 *
 * <p>输出与源文件同目录同名，重名不覆盖（{@code FileNames.uniqueTarget}）。
 * 日志与其它右键命令共用 {@code ~/.daliwan/convert.log}。
 */
public final class SvgCommand {

    /** 命令行开关；唯一来源是 {@link SvgToIcoConverter#FLAG}，避免菜单与转换各写一份。 */
    public static final String FLAG = SvgToIcoConverter.FLAG;

    private static final Path LOG_FILE = Path.of(
            System.getProperty("user.home"), ".daliwan", "convert.log");

    private SvgCommand() {
    }

    /** 命令行里是否包含本功能的开关。 */
    public static boolean matches(String[] args) {
        if (args == null) {
            return false;
        }
        for (String argument : args) {
            if (FLAG.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /** 执行一次右键菜单转换，结束后不返回 JavaFX。 */
    public static void run(String[] args) {
        if (!matches(args)) {
            PdfResultDialog.show(List.of(), "没有收到要转换的 SVG");
            return;
        }
        List<Path> files = PdfCommand.collect(args);
        if (files.isEmpty()) {
            PdfResultDialog.show(List.of(), "没有收到要转换的 SVG");
            return;
        }
        // 主窗口开着时只借用它的进程，本体该干什么还干什么，界面不动
        if (InstanceBridge.forward(FLAG, files)) {
            log("[delegate] " + files.size() + " 个文件交给已运行的实例（后台转 ICO）");
            return;
        }
        convert(files);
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
        Thread worker = new Thread(() -> convert(request.files()), "svg-convert");
        worker.setDaemon(true);
        worker.start();
    }

    /** 逐个文件转换并弹一张结果卡片；某个文件失败不影响其余文件。 */
    private static void convert(List<Path> files) {
        List<PdfCommand.Outcome> outcomes = new ArrayList<>(files.size());
        for (Path file : files) {
            long startedAt = System.currentTimeMillis();
            try {
                if (!Files.isRegularFile(file)) {
                    throw new IllegalStateException("文件不存在或已被移动");
                }
                if (!SvgToIcoConverter.isSupported(file)) {
                    throw new IllegalStateException("只支持 "
                            + SvgToIcoConverter.supportedExtensions() + " 文件");
                }
                Path output = targetOf(file);
                SvgToIcoConverter.convert(file, output);
                outcomes.add(new PdfCommand.Outcome(file, output, null));
                log("[ok] " + file + " -> " + output + " ("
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
        return SvgToIcoConverter.extensions();
    }

    /**
     * 输出路径：同目录、同名、换扩展名；重名自动加序号，绝不覆盖。
     *
     * <p>包级可见是为了单元测试——命名规则比重转换更容易出错。
     */
    static Path targetOf(Path source) {
        Path absolute = source.toAbsolutePath();
        Path directory = absolute.getParent();
        String base = FileNames.baseName(absolute.getFileName().toString());
        return FileNames.uniqueTarget(directory, base + SvgToIcoConverter.EXTENSION);
    }

    /** 追加一行日志；超过上限先裁剪，避免无限制增长。 */
    private static synchronized void log(String line) {
        CommandLog.append(LOG_FILE, line);
    }
}
