package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.AvifConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AvifCommandTest {

    @Test
    @DisplayName("只认自己的两个开关，不抢别的命令")
    void detectsOwnFlags() {
        assertTrue(AvifCommand.matches(new String[]{"--avif-to-jpg", "D:\\图.avif"}));
        assertTrue(AvifCommand.matches(new String[]{"D:\\图.avif", "--avif-to-png"}));
        assertFalse(AvifCommand.matches(new String[]{"--to-pdf", "D:\\a.docx"}));
        assertFalse(AvifCommand.matches(new String[]{"--image-to-pdf", "D:\\a.png"}));
        assertFalse(AvifCommand.matches(new String[]{"--to-image", "D:\\a.pdf"}));
        assertFalse(AvifCommand.matches(new String[]{}));
        assertFalse(AvifCommand.matches(null));
    }

    @Test
    @DisplayName("两个开关分别对应 JPG 与 PNG")
    void resolvesTarget() {
        assertEquals("--avif-to-jpg", AvifCommand.flagOf(new String[]{"--avif-to-jpg"}));
        assertEquals("--avif-to-png", AvifCommand.flagOf(new String[]{"--avif-to-png"}));
        assertNull(AvifCommand.flagOf(new String[]{"--to-pdf"}));

        assertEquals(AvifConverter.Target.JPG, AvifConverter.Target.fromFlag("--avif-to-jpg"));
        assertEquals(AvifConverter.Target.PNG, AvifConverter.Target.fromFlag("--avif-to-png"));
        assertNull(AvifConverter.Target.fromFlag("--avif-to-webp"));
    }

    @Test
    @DisplayName("输出到源文件旁边，换扩展名，重名加序号")
    void targetNaming(@TempDir Path dir) throws Exception {
        assertEquals(dir.toAbsolutePath().resolve("截图.jpg"),
                AvifCommand.targetOf(dir.resolve("截图.avif"), AvifConverter.Target.JPG));
        assertEquals(dir.toAbsolutePath().resolve("截图.png"),
                AvifCommand.targetOf(dir.resolve("截图.AVIF"), AvifConverter.Target.PNG));

        Files.writeString(dir.resolve("截图.jpg"), "old");
        assertEquals(dir.toAbsolutePath().resolve("截图(1).jpg"),
                AvifCommand.targetOf(dir.resolve("截图.avif"), AvifConverter.Target.JPG));
    }

    @Test
    @DisplayName("目标格式的扩展名与菜单文案对得上")
    void targetMetadata() {
        assertEquals(".jpg", AvifConverter.Target.JPG.extension());
        assertEquals(".png", AvifConverter.Target.PNG.extension());
        assertEquals("转 JPG", AvifConverter.Target.JPG.label());
        assertEquals("转 PNG", AvifConverter.Target.PNG.label());
        assertEquals(2, AvifConverter.flags().size());
    }
}
