package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.doc.ConversionException;
import com.daliwan.tool.core.doc.PdfToImageConverter;
import com.daliwan.tool.core.ipc.InstanceBridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 右键菜单：{@code 大力丸.exe --to-long-image "D:\合同.pdf"}。
 *
 * <p>与 {@link PdfImageCommand} 同构——不走 JavaFX、主窗口开着就并到那个实例、
 * 转完弹同一张结果卡片——区别只在产物：所有页纵向拼成一张 PNG，
 * 适合把多页合同、票据、聊天记录一次性看完或整张发出去。
 *
 * <p>日志与另外几条右键命令共用 {@code ~/.daliwan/convert.log}。
 */
public final class PdfLongImageCommand {

    private static final Path LOG_FILE = Path.of(
            System.getProperty("user.home"), ".daliwan", "convert.log");

    private PdfLongImageCommand() {
    }

    /** 命令行里是否包含「转长图」开关。 */
    public static boolean matches(String[] args) {
        if (args == null) {
            return false;
        }
        for (String argument : args) {
            if (PdfToImageConverter.LONG_FLAG.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /** 执行一次右键菜单转换，结束后不返回 JavaFX。 */
    public static void run(String[] args) {
        List<Path> files = PdfCommand.collect(args);
        if (files.isEmpty()) {
            PdfResultDialog.show(List.of(), "没有收到要转换的文件");
            return;
        }
        // 主窗口开着时只借用它的进程，本体该干什么还干什么，界面不动
        if (InstanceBridge.forward(PdfToImageConverter.LONG_FLAG, files)) {
            log("[delegate] " + files.size() + " 个文件交给已运行的实例（后台转长图）");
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
    public static void convertAsync(List<Path> files) {
        if (files == null || files.isEmpty()) {
            return;
        }
        Thread worker = new Thread(() -> convert(files), "pdf-to-long-image");
        worker.setDaemon(true);
        worker.start();
    }

    /** 逐个文件转换并弹一张结果卡片；不碰任何窗口状态。 */
    private static void convert(List<Path> files) {
        List<PdfCommand.Outcome> outcomes = new ArrayList<>(files.size());
        for (Path file : files) {
            long startedAt = System.currentTimeMillis();
            try {
                if (!Files.isRegularFile(file)) {
                    throw new ConversionException("文件不存在或已被移动");
                }
                List<Path> outputs = PdfToImageConverter.convertLong(file);
                Path display = outputs.get(0);
                outcomes.add(new PdfCommand.Outcome(file, display, null));
                String suffix = outputs.size() == 1 ? "长图" : outputs.size() + " 张长图";
                log("[ok] " + file + " -> " + display + "（" + suffix + "，"
                        + (System.currentTimeMillis() - startedAt) + " ms)");
            } catch (Exception e) {
                String message = e.getMessage() == null || e.getMessage().isBlank()
                        ? e.getClass().getSimpleName()
                        : e.getMessage();
                outcomes.add(new PdfCommand.Outcome(file, null, message));
                log("[fail] " + file + " : " + message.replace('\n', ' '));
            }
        }
        PdfResultDialog.show(outcomes, null);
    }

    /** 追加一行日志；超过上限先裁剪，避免无限制增长。 */
    private static synchronized void log(String line) {
        CommandLog.append(LOG_FILE, line);
    }
}
