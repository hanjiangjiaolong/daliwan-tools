package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.ToolSettings;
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

    /**
     * 取本次要用的压缩级别：命令行显式给了就按命令行的，否则读设置页里选的那一档。
     *
     * <p>右键菜单的命令行是安装时写进注册表的，不该为了换一档压缩重写注册表，
     * 所以默认档位放在 {@code settings.properties} 里每次现读。
     */
    static ImageCompressConverter.Level levelOf(String[] args) {
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                String argument = args[i];
                String value = null;
                if (argument.startsWith(ImageCompressConverter.LEVEL_FLAG + "=")) {
                    value = argument.substring(ImageCompressConverter.LEVEL_FLAG.length() + 1);
                } else if (ImageCompressConverter.LEVEL_FLAG.equals(argument) && i + 1 < args.length) {
                    value = args[i + 1];
                }
                if (value != null) {
                    return ImageCompressConverter.Level.parse(value);
                }
            }
        }
        return ImageCompressConverter.Level.parse(ToolSettings.load().imageCompressLevel());
    }

    /** 执行一次右键菜单压缩，结束后不返回 JavaFX。 */
    public static void run(String[] args) {
        List<Path> files = PdfCommand.collect(stripLevelArgs(args));
        if (files.isEmpty()) {
            PdfResultDialog.show(List.of(), "没有收到要压缩的图片");
            return;
        }
        ImageCompressConverter.Level level = levelOf(args);
        if (InstanceBridge.forward(ImageCompressConverter.FLAG, files)) {
            log("[delegate] " + files.size() + " 张图片交给已运行的实例（后台压缩，档位 " + level + "）");
            return;
        }
        convert(files, level);
    }

    /**
     * 去掉 {@code --compress-level small} 这类带值的开关，免得档位名被当成图片路径。
     */
    static String[] stripLevelArgs(String[] args) {
        if (args == null) {
            return new String[0];
        }
        List<String> kept = new ArrayList<>(args.length);
        for (int i = 0; i < args.length; i++) {
            String argument = args[i];
            if (argument.startsWith(ImageCompressConverter.LEVEL_FLAG + "=")) {
                continue;
            }
            if (ImageCompressConverter.LEVEL_FLAG.equals(argument)) {
                i++; // 跳过紧跟其后的档位名
                continue;
            }
            kept.add(argument);
        }
        return kept.toArray(new String[0]);
    }

    /**
     * 已运行的实例收到请求时调用：开一条后台线程压完再弹卡片，立刻返回。
     */
    public static void convertAsync(List<Path> files) {
        if (files == null || files.isEmpty()) {
            return;
        }
        ImageCompressConverter.Level level = levelOf(null);
        Thread worker = new Thread(() -> convert(files, level), "image-compress");
        worker.setDaemon(true);
        worker.start();
    }

    /** 逐张压缩并弹一张结果卡片；不碰任何窗口状态。 */
    private static void convert(List<Path> files, ImageCompressConverter.Level level) {
        List<PdfCommand.Outcome> outcomes = new ArrayList<>(files.size());
        for (Path file : files) {
            long startedAt = System.currentTimeMillis();
            try {
                if (!Files.isRegularFile(file)) {
                    throw new ConversionException("文件不存在或已被移动");
                }
                ImageCompressConverter.Result result = ImageCompressConverter.convert(file, level);
                if (result.compressed()) {
                    outcomes.add(new PdfCommand.Outcome(file, result.output(), null));
                    log("[ok] " + file + " -> " + result.output()
                            + "（" + human(result.originalBytes()) + " → " + human(result.compressedBytes())
                            + "，- " + result.savedPercent() + "%，" + level.label() + "，"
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
