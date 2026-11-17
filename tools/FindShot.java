import com.daliwan.tool.ui.JsonPane;
import com.daliwan.tool.ui.MainView;
import com.daliwan.tool.ui.ThemeManager;
import com.daliwan.tool.util.PngEncoder;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** JSON 查找条截图探针：view = text | tree | table，第二个参数是输出路径。 */
public class FindShot {

    private static final String SAMPLE = """
            {"code":0,"message":"ok","data":{"total":2,"page":1,"list":[\
            {"id":1001,"name":"张三","tags":["admin","dev"],"active":true,"score":98.5,"remark":null},\
            {"id":1002,"name":"李四","tags":[],"active":false,"score":76,"remark":"试用期"}]}}""";

    private static JsonPane pane;

    public static void main(String[] args) throws Exception {
        String mode = args[0];
        String output = args[1];
        Platform.startup(() -> {
            try {
                MainView view = new MainView();
                Stage stage = new Stage();
                Scene scene = new Scene(view, 1280, 820);
                ThemeManager.install(scene, "light");
                stage.setScene(scene);
                stage.show();
                stage.setX(-5000);
                view.selectFirst();
                selectJson(view);
                pane = findJsonPane(view);
                if (pane == null) {
                    throw new IllegalStateException("json pane not found");
                }
                pane.setContent(SAMPLE);

                switch (mode) {
                    case "tree" -> {
                        pane.buildNow();
                        later(700, () -> {
                            pane.findNow("试用期");
                            later(400, () -> shot(view, output));
                        });
                    }
                    case "table" -> {
                        pane.tableNow();
                        later(900, () -> {
                            pane.findNow("李四");
                            later(400, () -> shot(view, output));
                        });
                    }
                    default -> {
                        pane.findNow("张三");
                        later(400, () -> shot(view, output));
                    }
                }
                System.out.println("mode " + mode + " matches=" + pane.findMatchCount()
                        + " count=" + pane.findCountText());
            } catch (Exception ex) {
                ex.printStackTrace();
                Platform.exit();
            }
        });
        Thread.sleep(7000);
        System.exit(0);
    }

    private static void selectJson(MainView view) throws Exception {
        Field groupField = MainView.class.getDeclaredField("navGroup");
        groupField.setAccessible(true);
        ToggleGroup group = (ToggleGroup) groupField.get(view);
        for (Toggle toggle : group.getToggles()) {
            ToggleButton button = (ToggleButton) toggle;
            Object entry = button.getUserData();
            Method id = entry.getClass().getMethod("id");
            id.setAccessible(true);
            if ("json".equals(id.invoke(entry))) {
                button.fire();
                return;
            }
        }
        throw new IllegalStateException("json nav missing");
    }

    private static JsonPane findJsonPane(MainView view) throws Exception {
        Field contentField = MainView.class.getDeclaredField("content");
        contentField.setAccessible(true);
        StackPane content = (StackPane) contentField.get(view);
        for (Node child : content.getChildren()) {
            if (child instanceof JsonPane json) {
                return json;
            }
        }
        return null;
    }

    private static void later(double millis, Runnable action) {
        PauseTransition pause = new PauseTransition(Duration.millis(millis));
        pause.setOnFinished(event -> action.run());
        pause.play();
    }

    private static void shot(MainView view, String output) {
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
    }
}
