package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.AvifConverter;
import com.daliwan.tool.core.ipc.InstanceBridge;
import com.daliwan.tool.util.FileNames;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 右键菜单：{@code 大力丸.exe --avif-to-jpg "D:\图.avif"}。
 *
 * <p>与另外几条右键命令同构——不走 JavaFX、主窗口开着就并到那个实例、
 * 转完弹同一张结果卡片——输入换成 AVIF 图片，两个目标格式各占一个开关。
 *
 * <p>一个文件一张图：{@code 图.avif → 图.jpg}，就放在原图旁边，多选就逐个转，
 * 不像「图片转 PDF」那样合成一份。同名一律不覆盖（{@code FileNames.uniqueTarget}）。
 *
 * <p>日志与其它右键命令共用 {@code ~/.daliwan/convert.log}。
 */
public final class AvifCommand {

    private static final Path LOG_FILE = Path.of(
            System.getProperty("user.home"), ".daliwan", "convert.log");

    private AvifCommand() {
    }

    /** 命令行里是否包含 AVIF 转图片的开关。 */
    public static boolean matches(String[] args) {
        return flagOf(args) != null;
    }

    /** 命令行里的第一个 AVIF 开关；没有则返回 null。 */
    public static String flagOf(String[] args) {
        if (args == null) {
            return null;
        }
        for (String argument : args) {
            AvifConverter.Target target = AvifConverter.Target.fromFlag(argument);
            if (target != null) {
                return target.flag();
            }
        }
        return null;
    }

    /** 执行一次右键菜单转换，结束后不返回 JavaFX。 */
    public static void run(String[] args) {
        String flag = flagOf(args);
        if (flag == null) {
            PdfResultDialog.show(List.of(), "没有收到要转换的图片");
            return;
        }
        List<Path> files = PdfCommand.collect(args);
        if (files.isEmpty()) {
            PdfResultDialog.show(List.of(), "没有收到要转换的图片");
            return;
        }
        // 主窗口开着时只借用它的进程，本体该干什么还干什么，界面不动
        if (InstanceBridge.forward(flag, files)) {
            log("[delegate] " + files.size() + " 张图片交给已运行的实例（后台转 " + flag + "）");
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
        Thread worker = new Thread(() -> convert(files, flag), "avif-convert");
        worker.setDaemon(true);
        worker.start();
    }

    /** 逐个文件转换并弹一张结果卡片；某个文件失败不影响其余文件。 */
    private static void convert(List<Path> files, String flag) {
        AvifConverter.Target target = AvifConverter.Target.fromFlag(flag);
        if (target == null) {
            PdfResultDialog.show(List.of(), "不支持的转换开关：" + flag);
            return;
        }
        List<PdfCommand.Outcome> outcomes = new ArrayList<>(files.size());
        for (Path file : files) {
            long startedAt = System.currentTimeMillis();
            try {
                if (!Files.isRegularFile(file)) {
                    throw new IllegalStateException("文件不存在或已被移动");
                }
                if (!AvifConverter.isSupported(file)) {
                    throw new IllegalStateException("只支持 " + AvifConverter.supportedExtensions()
                            + " 文件");
                }
                Path output = targetOf(file, target);
                AvifConverter.convert(file, output, target);
                outcomes.add(new PdfCommand.Outcome(file, output, null));
                log("[ok] " + file + " -> " + output + " (" + flag + ", "
                        + (System.currentTimeMillis() - startedAt) + " ms)");
            } catch (Exception e) {
                // 不限定异常类型：解码原生库可能抛 Error 之外的任意运行时异常，
                // 右键路径不能让它冒到线程顶端——那样用户什么提示也看不到
                String message = e.getMessage() == null || e.getMessage().isBlank()
                        ? e.getClass().getSimpleName()
                        : e.getMessage();
                outcomes.add(new PdfCommand.Outcome(file, null, message));
                log("[fail] " + file + " : " + message.replace('\n', ' '));
            }
        }
        PdfResultDialog.show(outcomes, null);
    }

    /**
     * 输出路径：同目录、同名、换扩展名；重名自动加序号，绝不覆盖。
     *
     * <p>包级可见是为了单元测试——命名规则比重编码更容易出错（大小写、没有扩展名、
     * 已经有同名文件）。
     */
    static Path targetOf(Path source, AvifConverter.Target target) {
        Path absolute = source.toAbsolutePath();
        Path directory = absolute.getParent();
        String base = FileNames.baseName(absolute.getFileName().toString());
        return FileNames.uniqueTarget(directory, base + target.extension());
    }

    /** 追加一行日志；超过上限先裁剪，避免无限制增长。 */
    private static synchronized void log(String line) {
        CommandLog.append(LOG_FILE, line);
    }
}
