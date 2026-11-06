import com.daliwan.tool.ui.HashPane;
import com.daliwan.tool.ui.MainView;
import com.daliwan.tool.ui.ThemeManager;
import com.daliwan.tool.util.PngEncoder;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** README 头图重拍（临时工具）：可指定主题、页面与输出路径。 */
public class NavShot {

    private static final String HASH_TEXT = "大力丸是一款本地运行的桌面工具箱，不联网、不上传。";

    public static void main(String[] args) throws Exception {
        String theme = args[0];
        String pageId = args[1];
        String output = args[2];
        Platform.startup(() -> {
            try {
                MainView view = new MainView();
                Stage stage = new Stage();
                Scene scene = new Scene(view, 1280, 820);
                ThemeManager.install(scene, theme);
                stage.setScene(scene);
                stage.show();
                stage.setX(-5000);
                view.selectFirst();

                Class<?> type = MainView.class;
                Field entries = type.getDeclaredField("ENTRIES");
                entries.setAccessible(true);
                List<?> list = (List<?>) entries.get(null);
                Object target = null;
                for (Object entry : list) {
                    Method id = entry.getClass().getMethod("id");
                    id.setAccessible(true);
                    if (pageId.equals(id.invoke(entry))) {
                        target = entry;
                        break;
                    }
                }
                if (target == null) {
                    throw new IllegalStateException("no entry " + pageId);
                }
                // 走导航按钮的正常选中路径，让侧栏高亮跟着走
                Field groupField = type.getDeclaredField("navGroup");
                groupField.setAccessible(true);
                javafx.scene.control.ToggleGroup navGroup =
                        (javafx.scene.control.ToggleGroup) groupField.get(view);
                boolean hit = false;
                for (javafx.scene.control.Toggle toggle : navGroup.getToggles()) {
                    javafx.scene.control.ToggleButton button = (javafx.scene.control.ToggleButton) toggle;
                    Object entry = button.getUserData();
                    Method id = entry.getClass().getMethod("id");
                    id.setAccessible(true);
                    if (pageId.equals(id.invoke(entry))) {
                        button.fire();
                        hit = true;
                        break;
                    }
                }
                if (!hit) {
                    throw new IllegalStateException("toggle not found: " + pageId);
                }

                if ("hash".equals(pageId)) {
                    Field contentField = type.getDeclaredField("content");
                    contentField.setAccessible(true);
                    javafx.scene.layout.StackPane content =
                            (javafx.scene.layout.StackPane) contentField.get(view);
                    for (javafx.scene.Node child : content.getChildren()) {
                        if (child instanceof HashPane pane) {
                            pane.setContent(HASH_TEXT);
                        }
                    }
                }

                javafx.animation.PauseTransition wait = new javafx.animation.PauseTransition(
                        javafx.util.Duration.millis(1000));
                wait.setOnFinished(e -> {
                    try {
                        SnapshotParameters params = new SnapshotParameters();
                        WritableImage image = view.snapshot(params, null);
                        int w = (int) image.getWidth();
                        int h = (int) image.getHeight();
                        PixelReader reader = image.getPixelReader();
                        int[] pixels = new int[w * h];
                        reader.getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
                        File out = new File(output);
                        out.getParentFile().mkdirs();
                        PngEncoder.write(out.toPath(), pixels, w, h);
                        System.out.println("saved " + out.getAbsolutePath());
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                    Platform.exit();
                });
                wait.play();
            } catch (Exception ex) {
                ex.printStackTrace();
                Platform.exit();
            }
        });
        Thread.sleep(5000);
        System.exit(0);
    }
}
