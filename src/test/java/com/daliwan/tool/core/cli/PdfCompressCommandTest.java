package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.doc.PdfCompressConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfCompressCommandTest {

    @Test
    @DisplayName("只认自己的开关，不与其它 PDF 命令串台")
    void matchesOwnFlagOnly() {
        assertTrue(PdfCompressCommand.matches(new String[]{"--compress-pdf", "a.pdf"}));
        assertFalse(PdfCompressCommand.matches(new String[]{"--to-image", "a.pdf"}));
        assertFalse(PdfCompressCommand.matches(new String[]{"--compress-image", "a.png"}));
        assertFalse(PdfCompressCommand.matches((String[]) null));
        assertFalse(PdfCompressCommand.matches(new String[]{}));
    }

    @Test
    @DisplayName("--pdf-level 的取值不会被当成 PDF 路径")
    void stripsLevelArguments() {
        String[] files = PdfCompressCommand.stripLevelArgs(
                new String[]{"--compress-pdf", "--pdf-level", "small", "a.pdf", "b.pdf"});
        assertEquals(List.of("--compress-pdf", "a.pdf", "b.pdf"), List.of(files));

        String[] equals = PdfCompressCommand.stripLevelArgs(
                new String[]{"--compress-pdf", "--pdf-level=high", "a.pdf"});
        assertEquals(List.of("--compress-pdf", "a.pdf"), List.of(equals));

        assertEquals(List.of(), List.of(PdfCompressCommand.stripLevelArgs(null)));
    }

    @Test
    @DisplayName("命令行显式给的档位优先，两种写法都认")
    void readsLevelFromArgs() {
        assertEquals(PdfCompressConverter.Level.SMALL, PdfCompressCommand.levelOf(
                new String[]{"--compress-pdf", "--pdf-level", "small", "a.pdf"}));
        assertEquals(PdfCompressConverter.Level.HIGH, PdfCompressCommand.levelOf(
                new String[]{"--pdf-level=HIGH", "--compress-pdf", "a.pdf"}));
        assertEquals(PdfCompressConverter.Level.NORMAL, PdfCompressCommand.levelOf(
                new String[]{"--pdf-level", "超大", "a.pdf"}));
    }

    @Test
    @DisplayName("参数顺序无关：先文件后开关也能收集")
    void collectsFilesRegardlessOfOrder() {
        List<Path> files = PdfCommand.collect(PdfCompressCommand.stripLevelArgs(
                new String[]{"a.pdf", "--pdf-level", "small", "--compress-pdf", "b.pdf"}));
        assertEquals(List.of(Path.of("a.pdf"), Path.of("b.pdf")), files);
    }
}
