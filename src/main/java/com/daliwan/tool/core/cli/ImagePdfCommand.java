package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.doc.ImageToPdfConverter;
import com.daliwan.tool.core.ipc.InstanceBridge;
import com.daliwan.tool.util.FileNames;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 右键菜单：{@code 大力丸.exe --image-to-pdf "D:\扫描件1.png"}。
 *
 * <p>与另外几条右键命令同构——不走 JavaFX、主窗口开着就并到那个实例、
 * 转完弹同一张结果卡片——只是输入换成了图片。
 *
 * <p>产物怎么放，跟「PDF 转图片」正好相反：
 * <ul>
 *   <li><b>单张图片</b>：{@code 照片.png → 照片.pdf}，直接放在图片旁边；</li>
 *   <li><b>多张图片</b>：合成一份 {@code 图片合集.pdf}，按选择顺序一页一张，
 *       放第一张图片所在的目录。多选时就该得到一份文档，而不是一堆各转各的 PDF。</li>
 * </ul>
 *
 * <p>同名一律不覆盖（{@link FileNames#uniqueTarget}），重复点一次不会把上一次的结果冲掉。
 *
 * <p>日志与其它右键命令共用 {@code ~/.daliwan/convert.log}。
 */
public final class ImagePdfCommand {

    /** 多张图片合成时的默认文件名。 */
    static final String MERGED_NAME = "图片合集.pdf";

    private static final Path LOG_FILE = Path.of(
            System.getProperty("user.home"), ".daliwan", "convert.log");

    private ImagePdfCommand() {
    }

    /** 命令行里是否包含「图片转 PDF」开关。 */
    public static boolean matches(String[] args) {
        if (args == null) {
            return false;
        }
        for (String argument : args) {
            if (ImageToPdfConverter.FLAG.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /** 执行一次右键菜单转换，结束后不返回 JavaFX。 */
    public static void run(String[] args) {
        List<Path> files = PdfCommand.collect(args);
        if (files.isEmpty()) {
            PdfResultDialog.show(List.of(), "没有收到要转换的图片");
            return;
        }
        // 主窗口开着时只借用它的进程，本体该干什么还干什么，界面不动
        if (InstanceBridge.forward(ImageToPdfConverter.FLAG, files)) {
            log("[delegate] " + files.size() + " 张图片交给已运行的实例（后台转 PDF）");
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
        Thread worker = new Thread(() -> convert(files), "image-to-pdf");
        worker.setDaemon(true);
        worker.start();
    }

    /** 先筛掉不能用的文件，再把剩下的合成一份 PDF 并弹结果卡片。 */
    private static void convert(List<Path> files) {
        List<PdfCommand.Outcome> outcomes = new ArrayList<>();
        List<Path> usable = new ArrayList<>(files.size());
        for (Path file : files) {
            if (!Files.isRegularFile(file)) {
                outcomes.add(new PdfCommand.Outcome(file, null, "文件不存在或已被移动"));
            } else if (!ImageToPdfConverter.isSupported(file)) {
                outcomes.add(new PdfCommand.Outcome(file, null,
                        "不支持的图片格式（支持 " + ImageToPdfConverter.supportedExtensions() + "）"));
            } else {
                usable.add(file);
            }
        }
        if (usable.isEmpty()) {
            PdfResultDialog.show(outcomes, null);
            return;
        }

        long startedAt = System.currentTimeMillis();
        Path output = targetOf(usable);
        try {
            new ImageToPdfConverter().convert(usable, output);
            // 成功那条放最前：卡片先给结果，后面才是被跳过的文件
            outcomes.add(0, new PdfCommand.Outcome(usable.get(0), output, null));
            log("[ok] " + describe(usable) + " -> " + output + "（" + usable.size() + " 页，"
                    + (System.currentTimeMillis() - startedAt) + " ms)");
        } catch (Exception e) {
            // 不限定异常类型：读图阶段可能抛未包装的运行时异常（比如损坏的 TIFF），
            // 右键路径不能让它冒到线程顶端——那样用户什么提示也看不到
            String message = e.getMessage() == null || e.getMessage().isBlank()
                    ? e.getClass().getSimpleName()
                    : e.getMessage();
            outcomes.add(0, new PdfCommand.Outcome(usable.get(0), null, message));
            log("[fail] " + describe(usable) + " : " + message.replace('\n', ' '));
        }
        PdfResultDialog.show(outcomes, null);
    }

    /**
     * 输出路径：单张用图片自己的名字，多张用「图片合集」，都放第一张图片所在目录。
     *
     * <p>包级可见是为了单元测试——命名规则比转换本身更容易出错（重名、大小写、
     * 没有扩展名的文件），值得单独钉住。
     */
    static Path targetOf(List<Path> images) {
        Path first = images.get(0).toAbsolutePath();
        Path directory = first.getParent();
        String name = images.size() == 1
                ? FileNames.baseName(first.getFileName().toString()) + ".pdf"
                : MERGED_NAME;
        return FileNames.uniqueTarget(directory, name);
    }

    /** 日志里怎么称呼这一批文件：单张写名字，多张写张数。 */
    private static String describe(List<Path> images) {
        return images.size() == 1
                ? images.get(0).getFileName().toString()
                : images.size() + " 张图片";
    }

    /** 追加一行日志；超过上限先裁剪，避免无限制增长。 */
    private static synchronized void log(String line) {
        CommandLog.append(LOG_FILE, line);
    }
}
