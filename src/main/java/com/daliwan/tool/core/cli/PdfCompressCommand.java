package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.ToolSettings;
import com.daliwan.tool.core.doc.ConversionException;
import com.daliwan.tool.core.doc.PdfCompressConverter;
import com.daliwan.tool.core.ipc.InstanceBridge;
import com.daliwan.tool.util.ByteSizes;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 右键菜单：{@code 大力丸.exe --compress-pdf "D:\合同.pdf"}。
 *
 * <p>与其它右键命令同构——不走 JavaFX、主窗口开着就并到那个实例、压完弹同一张结果卡片。
 * 只重压文档里的图片，文字与矢量内容保持原样；没有可压的图片（纯文字 PDF）或压完反而更大时跳过，
 * 不留一个更大的垃圾文件。
 *
 * <p>档位默认取设置页里的「压缩强度」（与图片压缩共用），命令行也可用
 * {@code --pdf-level high|normal|small} 临时覆盖。
 *
 * <p>日志与另外几条右键命令共用 {@code ~/.daliwan/convert.log}。
 */
public final class PdfCompressCommand {

    private static final Path LOG_FILE = Path.of(
            System.getProperty("user.home"), ".daliwan", "convert.log");

    private PdfCompressCommand() {
    }

    /** 命令行里是否包含「压缩 PDF」开关。 */
    public static boolean matches(String[] args) {
        if (args == null) {
            return false;
        }
        for (String argument : args) {
            if (PdfCompressConverter.FLAG.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 取本次要用的档位：命令行显式给了就按命令行的，否则读设置页里选的那一档。
     *
     * <p>与图片压缩共用同一个「压缩强度」，右键菜单的命令行不必为换档重写注册表。
     */
    static PdfCompressConverter.Level levelOf(String[] args) {
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                String argument = args[i];
                String value = null;
                if (argument.startsWith(PdfCompressConverter.LEVEL_FLAG + "=")) {
                    value = argument.substring(PdfCompressConverter.LEVEL_FLAG.length() + 1);
                } else if (PdfCompressConverter.LEVEL_FLAG.equals(argument) && i + 1 < args.length) {
                    value = args[i + 1];
                }
                if (value != null) {
                    return PdfCompressConverter.Level.parse(value);
                }
            }
        }
        return PdfCompressConverter.Level.parse(ToolSettings.load().imageCompressLevel());
    }

    /** 执行一次右键菜单压缩，结束后不返回 JavaFX。 */
    public static void run(String[] args) {
        List<Path> files = PdfCommand.collect(stripLevelArgs(args));
        if (files.isEmpty()) {
            PdfResultDialog.show(List.of(), "没有收到要压缩的 PDF");
            return;
        }
        PdfCompressConverter.Level level = levelOf(args);
        if (InstanceBridge.forward(PdfCompressConverter.FLAG, files)) {
            log("[delegate] " + files.size() + " 个 PDF 交给已运行的实例（后台压缩，档位 " + level + "）");
            return;
        }
        convert(files, level);
    }

    /**
     * 去掉 {@code --pdf-level small} 这类带值的开关，免得档位名被当成 PDF 路径。
     */
    static String[] stripLevelArgs(String[] args) {
        if (args == null) {
            return new String[0];
        }
        List<String> kept = new ArrayList<>(args.length);
        for (int i = 0; i < args.length; i++) {
            String argument = args[i];
            if (argument.startsWith(PdfCompressConverter.LEVEL_FLAG + "=")) {
                continue;
            }
            if (PdfCompressConverter.LEVEL_FLAG.equals(argument)) {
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
        PdfCompressConverter.Level level = levelOf(null);
        Thread worker = new Thread(() -> convert(files, level), "pdf-compress");
        worker.setDaemon(true);
        worker.start();
    }

    /** 逐个压缩并弹一张结果卡片；不碰任何窗口状态。 */
    private static void convert(List<Path> files, PdfCompressConverter.Level level) {
        List<PdfCommand.Outcome> outcomes = new ArrayList<>(files.size());
        for (Path file : files) {
            long startedAt = System.currentTimeMillis();
            try {
                if (!Files.isRegularFile(file)) {
                    throw new ConversionException("文件不存在或已被移动");
                }
                PdfCompressConverter.Result result = PdfCompressConverter.compress(file, level);
                if (result.compressed()) {
                    outcomes.add(new PdfCommand.Outcome(file, result.output(), null));
                    log("[ok] " + file + " -> " + result.output()
                            + "（" + ByteSizes.format(result.originalBytes()) + " → "
                            + ByteSizes.format(result.compressedBytes()) + "，- "
                            + result.savedPercent() + "%，重压 " + result.images() + " 张图，"
                            + level.label() + "，"
                            + (System.currentTimeMillis() - startedAt) + " ms)");
                } else if (result.images() == 0) {
                    String message = "没有可压缩的图片，已跳过（原文件 "
                            + ByteSizes.format(result.originalBytes()) + "）";
                    outcomes.add(new PdfCommand.Outcome(file, null, message));
                    log("[skip] " + file + " 没有可压缩的图片");
                } else {
                    String message = "压缩后反而更大，已跳过（原文件 "
                            + ByteSizes.format(result.originalBytes()) + "）";
                    outcomes.add(new PdfCommand.Outcome(file, null, message));
                    log("[skip] " + file + " 压缩后 " + ByteSizes.format(result.compressedBytes())
                            + " 反而更大");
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

    /** 追加一行日志；超过上限先裁剪，避免无限制增长。 */
    private static synchronized void log(String line) {
        CommandLog.append(LOG_FILE, line);
    }
}
