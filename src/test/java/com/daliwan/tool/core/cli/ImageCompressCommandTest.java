package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.doc.ImageCompressConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageCompressCommandTest {

    @Test
    @DisplayName("只认自己的开关，不与其它转换串台")
    void matchesOwnFlagOnly() {
        assertTrue(ImageCompressCommand.matches(new String[]{"--compress-image", "a.png"}));
        assertFalse(ImageCompressCommand.matches(new String[]{"--to-pdf", "a.pdf"}));
        assertFalse(ImageCompressCommand.matches(new String[]{"--image-to-pdf", "a.png"}));
        assertFalse(ImageCompressCommand.matches((String[]) null));
        assertFalse(ImageCompressCommand.matches(new String[]{}));
    }

    @Test
    @DisplayName("--compress-level 的取值不会被当成图片路径")
    void stripsLevelArguments() {
        String[] files = ImageCompressCommand.stripLevelArgs(
                new String[]{"--compress-image", "--compress-level", "small", "a.png", "b.jpg"});
        assertEquals(List.of("--compress-image", "a.png", "b.jpg"), List.of(files));

        String[] equals = ImageCompressCommand.stripLevelArgs(
                new String[]{"--compress-image", "--compress-level=high", "a.png"});
        assertEquals(List.of("--compress-image", "a.png"), List.of(equals));

        assertEquals(List.of(), List.of(ImageCompressCommand.stripLevelArgs(null)));
    }

    @Test
    @DisplayName("命令行显式给的档位优先，两种写法都认")
    void readsLevelFromArgs() {
        assertEquals(ImageCompressConverter.Level.SMALL, ImageCompressCommand.levelOf(
                new String[]{"--compress-image", "--compress-level", "small", "a.png"}));
        assertEquals(ImageCompressConverter.Level.HIGH, ImageCompressCommand.levelOf(
                new String[]{"--compress-level=HIGH", "--compress-image", "a.png"}));
        // 认不出就回落到标准，不因为写错一个词就不干活
        assertEquals(ImageCompressConverter.Level.NORMAL, ImageCompressCommand.levelOf(
                new String[]{"--compress-level", "超大", "a.png"}));
    }

    @Test
    @DisplayName("参数顺序无关：先文件后开关也能收集")
    void collectsFilesRegardlessOfOrder() {
        List<Path> files = PdfCommand.collect(ImageCompressCommand.stripLevelArgs(
                new String[]{"a.png", "--compress-level", "small", "--compress-image", "b.png"}));
        assertEquals(List.of(Path.of("a.png"), Path.of("b.png")), files);
    }
}
