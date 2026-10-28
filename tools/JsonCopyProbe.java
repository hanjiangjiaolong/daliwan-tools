import com.daliwan.tool.ui.JsonPane;
import com.daliwan.tool.ui.ThemeManager;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.input.Clipboard;
import javafx.stage.Stage;
import org.fxmisc.richtext.CodeArea;

import java.lang.reflect.Field;

/**
 * 复现「复制上面一行到下面一行」：格式化之后在文本视图里选中第 2 行 → 复制 →
 * 光标挪到行尾换行 → 粘贴，看文本到底变没变。
 *
 * <p>临时探针，验证完即删。用法 {@code JsonCopyProbe}。
 */
public class JsonCopyProbe {

    private static final String JSON =
            "{\"code\":0,\"list\":[{\"id\":1,\"name\":\"张三\"},{\"id\":2,\"name\":\"李四\"}]}";

    private static final Object LOCK = new Object();

    public static void main(String[] args) throws Exception {
        Platform.startup(() -> {
            try {
                JsonPane pane = new JsonPane();
                Stage stage = new Stage();
                Scene scene = new Scene(pane, 900, 520);
                ThemeManager.install(scene, "light");
                stage.setScene(scene);
                stage.show();

                Thread worker = new Thread(() -> {
                    sleep(600);
                    Platform.runLater(() -> {
                        try {
                            Field field = JsonPane.class.getDeclaredField("editor");
                            field.setAccessible(true);
                            Object editor = field.get(pane);
                            CodeArea area = (CodeArea) editor.getClass()
                                    .getMethod("codeArea").invoke(editor);

                            pane.setContent(JSON);
                            pane.formatNow();
                            sleep(400);
                            System.out.println("[格式化后]");
                            System.out.println(area.getText());
                            System.out.println("[段落数] " + area.getParagraphs().size());

                            // 1) 选中第 2 行（不含换行）复制
                            int start = area.getAbsolutePosition(1, 0);
                            int end = start + area.getParagraph(1).length();
                            area.selectRange(start, end);
                            area.requestFocus();
                            System.out.println("[选中] \"" + area.getSelectedText() + "\"");
                            area.copy();
                            sleep(200);
                            Clipboard board = Clipboard.getSystemClipboard();
                            System.out.println("[剪贴板] " + board.hasString()
                                    + " 内容=\"" + board.getString() + "\"");

                            // 2) 光标挪到这一行末尾，敲个换行，再粘贴
                            int caret = area.getAbsolutePosition(1, 0) + area.getParagraph(1).length();
                            area.moveTo(caret);
                            area.insertText(caret, "\n");
                            sleep(100);
                            area.moveTo(caret + 1);
                            System.out.println("[光标] " + area.getCaretPosition()
                                    + " 选中区 " + area.getSelection());
                            area.paste();
                            sleep(400);
                            System.out.println("[粘贴后]");
                            System.out.println(area.getText());
                            System.out.println("[校验状态] " + pane.status());

                            // 3) 外部写入剪贴板再粘贴（模拟从别处复制）
                            javafx.scene.input.ClipboardContent content =
                                    new javafx.scene.input.ClipboardContent();
                            content.putString("  \"copied\": true,");
                            Clipboard.getSystemClipboard().setContent(content);
                            area.moveTo(area.getAbsolutePosition(2, 0));
                            area.paste();
                            sleep(400);
                            System.out.println("[外部粘贴后]");
                            System.out.println(area.getText());
                        } catch (Exception e) {
                            System.out.println("[异常] " + e);
                            e.printStackTrace();
                        }
                        synchronized (LOCK) {
                            LOCK.notifyAll();
                        }
                    });
                });
                worker.setDaemon(true);
                worker.start();
            } catch (Exception e) {
                e.printStackTrace();
            }
        });

        synchronized (LOCK) {
            LOCK.wait(20000);
        }
        System.exit(0);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
