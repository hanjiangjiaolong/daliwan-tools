import com.daliwan.tool.DaliwanApplication;
import com.daliwan.tool.core.ToolSettings;
import javafx.application.Application;
import javafx.stage.Stage;

/**
 * 窗口记忆端到端探针：真跑 DaliwanApplication.start() / stop()，一个 JVM 跑一个阶段。
 *
 * <p>用法：{@code WindowStateProbe save|restore|max-restore}
 * <ul>
 *   <li>{@code save}：无记录起步 → 把窗口改成 1100×700 → stop() → 打印落盘结果
 *   <li>{@code restore}：起步 → 打印窗口尺寸（应还原 1100×700）→ 最大化 → stop()
 *   <li>{@code max-restore}：起步 → 打印尺寸与最大化状态（应 1100×700 + 最大化）
 * </ul>
 * 探针运行期间用户真实配置已被挪走，跑完删掉探针写出的配置再还原。
 */
public class WindowStateProbe {

    private static String mode;

    /** 真正的 Application 放内部类：外层 main 不继承 Application，绕开启动器对 fat jar 的检查。 */
    public static class ProbeApp extends Application {

        @Override
        public void start(Stage stage) throws Exception {
        DaliwanApplication app = new DaliwanApplication();
        app.start(stage);

        switch (mode) {
            case "save" -> {
                // 等一帧让初始布局落定，再改尺寸模拟用户拖拽
                javafx.application.Platform.runLater(() -> {
                    stage.setWidth(1100);
                    stage.setHeight(700);
                    // 再等一帧让监听器都吃完变化
                    javafx.application.Platform.runLater(() -> {
                        try {
                            app.stop();
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        ToolSettings after = ToolSettings.load();
                        System.out.println("PROBE saved width=" + after.windowWidth()
                                + " height=" + after.windowHeight()
                                + " maximized=" + after.windowMaximized());
                        javafx.application.Platform.exit();
                    });
                });
            }
            case "restore" -> {
                javafx.application.Platform.runLater(() -> {
                    System.out.println("PROBE restored width=" + stage.getWidth()
                            + " height=" + stage.getHeight()
                            + " maximized=" + stage.isMaximized());
                    // 第二步：最大化再退出，验证「最大化时仍记住普通态尺寸」
                    stage.setMaximized(true);
                    javafx.application.Platform.runLater(() -> {
                        try {
                            app.stop();
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        ToolSettings after = ToolSettings.load();
                        System.out.println("PROBE after-max saved width=" + after.windowWidth()
                                + " height=" + after.windowHeight()
                                + " maximized=" + after.windowMaximized());
                        javafx.application.Platform.exit();
                    });
                });
            }
            case "max-restore" -> {
                javafx.application.Platform.runLater(() -> {
                    System.out.println("PROBE max-restore width=" + stage.getWidth()
                            + " height=" + stage.getHeight()
                            + " maximized=" + stage.isMaximized());
                    try {
                        app.stop();
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    ToolSettings after = ToolSettings.load();
                    System.out.println("PROBE saved width=" + after.windowWidth()
                            + " height=" + after.windowHeight()
                            + " maximized=" + after.windowMaximized());
                    javafx.application.Platform.exit();
                });
            }
            default -> {
                System.out.println("PROBE unknown mode: " + mode);
                javafx.application.Platform.exit();
            }
        }
        }
    }

    public static void main(String[] args) {
        mode = args.length > 0 ? args[0] : "";
        Application.launch(ProbeApp.class, args);
    }
}
