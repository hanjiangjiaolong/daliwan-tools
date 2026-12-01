package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.doc.ConversionException;
import com.daliwan.tool.core.doc.ImageCompressConverter;
import com.daliwan.tool.core.ipc.InstanceBridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 右键菜单：{@code 大力丸.exe --compress-image "D:\照片.jpg"}。
 *
 * <p>与其它右键命令同构——不走 JavaFX、主窗口开着就并到那个实例、转完弹同一张结果卡片。
 * 逐张压缩，压不动的（已经很小）跳过并给出提示，不留更大的垃圾文件。
 *
 * <p>日志与另外几条右键命令共用 {@code ~/.daliwan/convert.log}。
 */
public final class ImageCompressCommand {

    private static final Path LOG_FILE = Path.of(
            System.getProperty("user.home"), ".daliwan", "convert.log");

    private ImageCompressCommand() {
    }

    /** 命令行里是否包含「压缩图片」开关。 */
    public static boolean matches(String[] args) {
        if (args == null) {
            return false;
        }
        for (String argument : args) {
            if (ImageCompressConverter.FLAG.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /** 执行一次右键菜单压缩，结束后不返回 JavaFX。 */
    public static void run(String[] args) {
        List<Path> files = PdfCommand.collect(args);
        if (files.isEmpty()) {
            PdfResultDialog.show(List.of(), "没有收到要压缩的图片");
            return;
        }
        if (InstanceBridge.forward(ImageCompressConverter.FLAG, files)) {
            log("[delegate] " + files.size() + " 张图片交给已运行的实例（后台压缩）");
            return;
        }
        convert(files);
    }

    /**
     * 已运行的实例收到请求时调用：开一条后台线程压完再弹卡片，立刻返回。
     */
    public static void convertAsync(List<Path> files) {
        if (files == null || files.isEmpty()) {
            return;
        }
        Thread worker = new Thread(() -> convert(files), "image-compress");
        worker.setDaemon(true);
        worker.start();
    }

    /** 逐张压缩并弹一张结果卡片；不碰任何窗口状态。 */
    private static void convert(List<Path> files) {
        List<PdfCommand.Outcome> outcomes = new ArrayList<>(files.size());
        for (Path file : files) {
            long startedAt = System.currentTimeMillis();
            try {
                if (!Files.isRegularFile(file)) {
                    throw new ConversionException("文件不存在或已被移动");
                }
                ImageCompressConverter.Result result = ImageCompressConverter.convert(file);
                if (result.compressed()) {
                    outcomes.add(new PdfCommand.Outcome(file, result.output(), null));
                    log("[ok] " + file + " -> " + result.output()
                            + "（" + human(result.originalBytes()) + " → " + human(result.compressedBytes())
                            + "，- " + result.savedPercent() + "%，"
                            + (System.currentTimeMillis() - startedAt) + " ms)");
                } else {
                    outcomes.add(new PdfCommand.Outcome(file, null,
                            "已经较小，压缩后反而更大，已跳过（原图 " + human(result.originalBytes()) + "）"));
                    log("[skip] " + file + " 已经较小，压缩后 " + human(result.compressedBytes()) + " 反而更大");
                }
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

    /** 人类可读的大小：不足 1 MB 用 KB。 */
    private static String human(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0);
        }
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0);
    }

    /** 追加一行日志；超过上限先裁剪，避免无限制增长。 */
    private static synchronized void log(String line) {
        CommandLog.append(LOG_FILE, line);
    }
}
