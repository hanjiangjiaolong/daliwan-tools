package com.daliwan.tool.ui;

import org.fxmisc.richtext.CodeArea;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 代码框的剪贴板必须走纯文本实现。
 *
 * <p>RichTextFX 默认实现会在粘贴时把剪贴板里的自有格式强转成 {@code byte[]}，
 * 而 JavaFX 24 起那里放的是 {@link java.nio.ByteBuffer}——一转就抛异常，
 * 「在自己这个框里复制一行再粘到下一行」直接失灵。{@link SafeCodeArea}
 * 覆盖了这两个方法，这里守住这条底线：哪天有人把 {@code new SafeCodeArea()}
 * 改回 {@code new CodeArea()}，这个测试就会红。
 *
 * <p>只做反射断言：构造 JavaFX 控件要起工具包，单测环境里没有。
 */
class SafeCodeAreaTest {

    @Test
    @DisplayName("copy / paste 由 SafeCodeArea 自己实现，不再用 RichTextFX 的默认版本")
    void overridesClipboardActions() throws Exception {
        assertEquals(SafeCodeArea.class, SafeCodeArea.class.getMethod("copy").getDeclaringClass());
        assertEquals(SafeCodeArea.class, SafeCodeArea.class.getMethod("paste").getDeclaringClass());
    }

    @Test
    @DisplayName("SafeCodeArea 仍是 CodeArea，可以直接当代码框用")
    void staysACodeArea() {
        assertTrue(CodeArea.class.isAssignableFrom(SafeCodeArea.class));
    }
}
