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

/** 侧栏截图自检（临时工具）：确认导航里已经不剩 Office/PDF 转换页。 */
public class NavShot {

    public static void main(String[] args) throws Exception {
        String theme = args.length > 0 ? args[0] : "light";
        Platform.startup(() -> {
            MainView view = new MainView();
            Stage stage = new Stage();
            Scene scene = new Scene(view, 980, 1150);
            ThemeManager.install(scene, theme);
            stage.setScene(scene);
            stage.show();
            stage.setX(-4000);
            javafx.animation.PauseTransition wait = new javafx.animation.PauseTransition(javafx.util.Duration.millis(700));
            wait.setOnFinished(e -> {
                try {
                    SnapshotParameters params = new SnapshotParameters();
                    WritableImage image = view.snapshot(params, null);
                    int w = (int) image.getWidth();
                    int h = (int) image.getHeight();
                    PixelReader reader = image.getPixelReader();
                    int[] pixels = new int[w * h];
                    reader.getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
                    File out = new File("build/verify/nav-" + theme + ".png");
                    out.getParentFile().mkdirs();
                    PngEncoder.write(out.toPath(), pixels, w, h);
                    System.out.println("saved " + out.getAbsolutePath());
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                Platform.exit();
            });
            wait.play();
        });
        Thread.sleep(4000);
        System.exit(0);
    }
}
