package com.daliwan.tool.ui;

import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import org.fxmisc.richtext.CodeArea;

/**
 * 剪贴板只走纯文本的代码框。
 *
 * <p>RichTextFX 的复制除了纯文本，还会往剪贴板塞一份它自有的带样式数据
 * （{@code clipboard.getContent(私有格式)}），粘贴时先把这份数据取出来强转：
 *
 * <pre>
 * byte[] bytes = (byte[]) clipboard.getContent(format);
 * </pre>
 *
 * JavaFX 24 起（我们现在是 25）剪贴板里的二进制数据改用 {@link java.nio.ByteBuffer}
 * 存放，这一句就抛 {@code ClassCastException}，整个粘贴动作跟着没掉。
 *
 * <p>表现很迷惑人：**从记事本、IDEA 这类只放纯文本的地方复制过来是好的**（剪贴板里
 * 没有那个私有格式，走不到强转那一步），唯独「在自己这个框里复制一行、再粘到下一行」
 * 怎么按 Ctrl+V 都没反应——因为自己复制的那一份恰好带着那个格式。
 *
 * <p>这里覆盖 copy / paste，两个方向都只读写纯文本：JSON 与 SQL 本来就是纯文本，
 * 带样式跨程序复制没有意义。剪切是「复制 + 删掉选中区」，走的是 copy，一并安全。
 */
public class SafeCodeArea extends CodeArea {

    @Override
    public void copy() {
        String selected = getSelectedText();
        if (selected == null || selected.isEmpty()) {
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(selected);
        Clipboard.getSystemClipboard().setContent(content);
    }

    @Override
    public void paste() {
        Clipboard board = Clipboard.getSystemClipboard();
        if (!board.hasString()) {
            return;
        }
        String text = board.getString();
        if (text != null && !text.isEmpty()) {
            replaceSelection(text);
        }
    }
}
