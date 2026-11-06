package com.daliwan.tool.core.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImagePdfCommandTest {

    @Test
    @DisplayName("只认 --image-to-pdf，不会把 --to-pdf 抢过来")
    void detectsOwnFlag() {
        assertTrue(ImagePdfCommand.matches(new String[]{"--image-to-pdf", "D:\\a.png"}));
        assertTrue(ImagePdfCommand.matches(new String[]{"D:\\a.png", "--image-to-pdf"}));
        assertFalse(ImagePdfCommand.matches(new String[]{"--to-pdf", "D:\\a.docx"}));
        assertFalse(ImagePdfCommand.matches(new String[]{"--to-image", "D:\\a.pdf"}));
        assertFalse(ImagePdfCommand.matches(new String[]{}));
        assertFalse(ImagePdfCommand.matches(null));
    }

    @Test
    @DisplayName("单张图片输出同名 PDF，就在图片旁边")
    void singleImageKeepsName(@TempDir Path dir) {
        Path image = dir.resolve("照片.png");
        assertEquals(dir.toAbsolutePath().resolve("照片.pdf"), ImagePdfCommand.targetOf(List.of(image)));
    }

    @Test
    @DisplayName("多张图片合成一份「图片合集.pdf」，放在第一张旁边")
    void manyImagesMergeIntoOne(@TempDir Path dir) {
        Path first = dir.resolve("a.png");
        Path second = dir.resolve("b.png");
        assertEquals(dir.toAbsolutePath().resolve("图片合集.pdf"),
                ImagePdfCommand.targetOf(List.of(first, second)));
    }

    @Test
    @DisplayName("同名文件已存在时追加序号，不覆盖上一次的结果")
    void neverOverwrites(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("照片.pdf"), "old");
        assertEquals(dir.toAbsolutePath().resolve("照片(1).pdf"),
                ImagePdfCommand.targetOf(List.of(dir.resolve("照片.png"))));

        Files.writeString(dir.resolve("图片合集.pdf"), "old");
        assertEquals(dir.toAbsolutePath().resolve("图片合集(1).pdf"),
                ImagePdfCommand.targetOf(List.of(dir.resolve("a.png"), dir.resolve("b.jpg"))));
    }

    @Test
    @DisplayName("扩展名大小写不影响输出名，去掉最后一段后缀即可")
    void stripsExtensionCaseInsensitively(@TempDir Path dir) {
        assertEquals(dir.toAbsolutePath().resolve("IMG_01.pdf"),
                ImagePdfCommand.targetOf(List.of(dir.resolve("IMG_01.JPEG"))));
    }
}
