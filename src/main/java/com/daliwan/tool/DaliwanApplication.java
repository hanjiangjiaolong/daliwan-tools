package com.daliwan.tool;

import com.daliwan.tool.core.ToolSettings;
import com.daliwan.tool.core.AvifConverter;
import com.daliwan.tool.core.cli.AvifCommand;
import com.daliwan.tool.core.cli.CsvCommand;
import com.daliwan.tool.core.cli.ImageCompressCommand;
import com.daliwan.tool.core.cli.ImagePdfCommand;
import com.daliwan.tool.core.cli.OfficeCommand;
import com.daliwan.tool.core.cli.PdfCommand;
import com.daliwan.tool.core.cli.PdfCompressCommand;
import com.daliwan.tool.core.cli.PdfImageCommand;
import com.daliwan.tool.core.cli.PdfLongImageCommand;
import com.daliwan.tool.core.cli.SvgCommand;
import com.daliwan.tool.core.doc.ImageCompressConverter;
import com.daliwan.tool.core.doc.ImageToPdfConverter;
import com.daliwan.tool.core.doc.PdfCompressConverter;
import com.daliwan.tool.core.doc.PdfToImageConverter;
import com.daliwan.tool.core.ipc.InstanceBridge;
import com.daliwan.tool.core.license.LicenseManager;
import com.daliwan.tool.ui.LicenseDialog;
import com.daliwan.tool.ui.MainView;
import com.daliwan.tool.ui.ThemeManager;
import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.InputStream;
import java.util.List;

/**
 * JavaFX 应用入口。
 *
 * <p>样式分两层：{@code app.css} 负责结构，主题文件负责配色，
 * 由 {@link ThemeManager} 在场景创建时按偏好（默认跟随系统）装配。
 *
 * <p>窗口尺寸记住上一次的样子（普通态宽高 + 是否最大化，存配置文件），
 * 换了更小的屏幕也照样起得来——记录值会夹进当前屏幕可用区域。
 * 首次启动（没记录）才按屏幕可用区域的比例给默认值，而不是写死像素：
 * 1366×768 的笔记本不会顶满屏幕，2K/4K 显示器上也不会缩成一小块。
 */
public class DaliwanApplication extends Application {

    /** 初始尺寸占屏幕可用区域的比例。高度比例偏保守，窗口上下留出呼吸空间。 */
    private static final double WIDTH_RATIO = 0.62;
    private static final double HEIGHT_RATIO = 0.78;

    /** 初始尺寸的上下限：低于下限界面太挤，高于上限则显得空旷。 */
    private static final double MIN_WIDTH = 880;
    private static final double MIN_HEIGHT = 600;
    private static final double MAX_WIDTH = 1600;
    private static final double MAX_HEIGHT = 900;

    /** 与屏幕可用区域之间至少留出的边距。 */
    private static final double SCREEN_MARGIN = 80;

    /** 与右键菜单通信的本地通道；只在窗口存活期间有效。 */
    private InstanceBridge bridge;

    /** 主窗口；退出时要读它的尺寸与最大化状态。 */
    private Stage stage;

    /** 普通态（非最大化）下的窗口尺寸；最大化时 JavaFX 读不到还原尺寸，靠监听器持续记录。 */
    private double normalWidth;
    private double normalHeight;

    /** 授权窗是否已弹出，避免连点多个文件时叠出多个窗口。 */
    private volatile boolean licenseDialogOpen;

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        ToolSettings persisted = ToolSettings.load();

        // 上次退出记过尺寸就沿用（夹进当前屏幕，换小屏/拔掉外接屏也不会起出屏外）；
        // 没记过才走默认比例
        double width;
        double height;
        if (persisted.windowWidth() > 0 && persisted.windowHeight() > 0) {
            width = clamp(persisted.windowWidth(), MIN_WIDTH, screen.getWidth() - SCREEN_MARGIN);
            height = clamp(persisted.windowHeight(), MIN_HEIGHT, screen.getHeight() - SCREEN_MARGIN);
        } else {
            width = clamp(screen.getWidth() * WIDTH_RATIO, MIN_WIDTH, MAX_WIDTH);
            height = clamp(screen.getHeight() * HEIGHT_RATIO, MIN_HEIGHT, MAX_HEIGHT);
            // 小屏幕上比例值仍可能超出可用区域（例如 1024×600），再收一次
            width = Math.min(width, screen.getWidth() - SCREEN_MARGIN);
            height = Math.min(height, screen.getHeight() - SCREEN_MARGIN);
        }
        normalWidth = width;
        normalHeight = height;

        MainView root = new MainView();
        Scene scene = new Scene(root, width, height);

        ThemeManager.install(scene, root.theme());

        stage.setTitle("大力丸");
        stage.getIcons().addAll(loadAppIcons());
        stage.setScene(scene);
        // 最小尺寸也按屏幕收缩，否则小屏幕上用户没法定到比它还小
        stage.setMinWidth(Math.min(MIN_WIDTH, screen.getWidth() - SCREEN_MARGIN / 2));
        stage.setMinHeight(Math.min(MIN_HEIGHT, screen.getHeight() - SCREEN_MARGIN / 2));

        if (persisted.windowWidth() > 0 && persisted.windowHeight() > 0) {
            // Scene 的宽高是内容区，窗口装饰会把它撑大一圈（Windows 上实测 +16/+39）；
            // 退出时记的是外框尺寸，这里对外框再设一次，否则每开一次窗口都会悄悄变大一圈
            stage.setWidth(width);
            stage.setHeight(height);
        }

        // 上次是最大化就继续最大化；放在 show 之前，避免先见小窗再弹大的那一下闪烁
        if (persisted.windowMaximized()) {
            stage.setMaximized(true);
        }

        // 持续记普通态尺寸：最大化期间窗口属性是全屏值，不能记；
        // 从最大化还原时会先翻 maximized 标志再变尺寸，两者都听、都过滤
        stage.maximizedProperty().addListener((obs, was, now) -> {
            if (!now) {
                normalWidth = stage.getWidth();
                normalHeight = stage.getHeight();
            }
        });
        stage.widthProperty().addListener((obs, was, now) -> {
            if (!stage.isMaximized()) {
                normalWidth = now.doubleValue();
            }
        });
        stage.heightProperty().addListener((obs, was, now) -> {
            if (!stage.isMaximized()) {
                normalHeight = now.doubleValue();
            }
        });

        // 先把窗口和标题交出去：首页要初始化 RichTextFX 那一套类（约 300 ms），
        // 放在 show 之前会把首帧一起堵住，用户看到的是白屏。
        // 注意不能用 runLater——它会并进同一批任务，照样排在首帧前面；
        // 用 AnimationTimer 等真正画过一帧，再把页面填进去
        root.primeFirstHeader();
        stage.show();

        new AnimationTimer() {
            private int frames;

            @Override
            public void handle(long now) {
                if (++frames < 2) {
                    return;
                }
                stop();
                root.selectFirst();
            }
        }.start();
        // 窗口开着时，右键请求并到这个实例，但只在后台转：不切页、不前置、不抢焦点，
        // 结果照旧用独立卡片，和程序没开时看到的一模一样
        bridge = InstanceBridge.start(request -> {
            // 试用在窗口开着时到期：先让用户激活，本次请求不执行
            if (!LicenseManager.system().status().usable()) {
                showLicenseDialog();
                return;
            }
            if (PdfCommand.FLAG.equals(request.flag())) {
                PdfCommand.convertAsync(request.files());
            } else if (PdfToImageConverter.FLAG.equals(request.flag())) {
                PdfImageCommand.convertAsync(request.files());
            } else if (PdfToImageConverter.LONG_FLAG.equals(request.flag())) {
                PdfLongImageCommand.convertAsync(request.files());
            } else if (PdfCompressConverter.FLAG.equals(request.flag())) {
                PdfCompressCommand.convertAsync(request.files());
            } else if (ImageToPdfConverter.FLAG.equals(request.flag())) {
                ImagePdfCommand.convertAsync(request.files());
            } else if (ImageCompressConverter.FLAG.equals(request.flag())) {
                ImageCompressCommand.convertAsync(request.files());
            } else if (AvifConverter.Target.fromFlag(request.flag()) != null) {
                AvifCommand.convertAsync(request);
            } else if (CsvCommand.matches(new String[]{request.flag()})) {
                CsvCommand.convertAsync(request);
            } else if (SvgCommand.matches(new String[]{request.flag()})) {
                SvgCommand.convertAsync(request);
            } else {
                OfficeCommand.convertAsync(request);
            }
        });
    }

    @Override
    public void stop() {
        saveWindowState();
        if (bridge != null) {
            bridge.close();
            bridge = null;
        }
    }

    /**
     * 把窗口的普通态尺寸与最大化状态写进配置文件，下次启动沿用。
     *
     * <p>这里重新 load 一份而不是复用界面那份：MainView 的实例在启动时装载，
     * 中途改设置都会即时落盘，所以此刻文件里就是最新值，重读再补窗口三个键最稳。
     * 写盘失败静默处理——记不住窗口大小不该打扰退出流程。
     */
    private void saveWindowState() {
        if (stage == null) {
            return;
        }
        try {
            ToolSettings settings = ToolSettings.load();
            boolean maximized = stage.isMaximized();
            // 最大化时 stage 的宽高是全屏值，不能记；用监听器攒下的普通态尺寸
            if (maximized) {
                settings.setWindowBounds(normalWidth, normalHeight);
            } else {
                settings.setWindowBounds(stage.getWidth(), stage.getHeight());
            }
            settings.setWindowMaximized(maximized);
            settings.save();
        } catch (Exception e) {
            // 配置目录不可写（只读盘、杀毒软件占用）就放弃记忆，不影响退出
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * 在主窗口上弹授权窗；同一时间只留一个，激活或关闭后放开。
     */
    private void showLicenseDialog() {
        if (licenseDialogOpen) {
            return;
        }
        licenseDialogOpen = true;
        Platform.runLater(() -> {
            try {
                LicenseDialog.show(stage, false);
            } finally {
                licenseDialogOpen = false;
            }
        });
    }

    /**
     * 加载窗口/任务栏图标。多尺寸都挂上，Windows 会按显示密度挑最清晰的一张。
     * PNG 由 tools/IconGen.java 生成后放入 src/main/resources/icons/。
     */
    private static List<Image> loadAppIcons() {
        List<Image> icons = new java.util.ArrayList<>();
        for (int size : new int[]{16, 24, 32, 48, 64, 128, 256}) {
            String path = "/icons/icon-" + size + ".png";
            try (InputStream in = DaliwanApplication.class.getResourceAsStream(path)) {
                if (in != null) {
                    icons.add(new Image(in));
                }
            } catch (Exception ignored) {
                // 图标缺失不影响主功能，跳过即可
            }
        }
        return icons;
    }

    public static void main(String[] args) {
        // 传类字面量而不是让 launch 反推：后者要用 Class.forName 从调用栈里猜主类，
        // 打进可执行 jar 后容易失败，传类名则没有这个不确定性
        launch(DaliwanApplication.class, args);
    }
}
