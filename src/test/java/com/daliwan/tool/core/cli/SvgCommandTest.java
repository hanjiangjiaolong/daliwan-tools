package com.daliwan.tool.core.cli;

import com.daliwan.tool.core.SvgToIcoConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SvgCommandTest {

    @Test
    @DisplayName("只认自己的开关，不与其它转换串台")
    void matchesOwnFlagOnly() {
        assertTrue(SvgCommand.matches(new String[]{"--svg-to-ico", "a.svg"}));
        assertFalse(SvgCommand.matches(new String[]{"--to-pdf", "a.svg"}));
        assertFalse(SvgCommand.matches(new String[]{"--csv-to-xlsx", "a.csv"}));
        assertFalse(SvgCommand.matches((String[]) null));
        assertFalse(SvgCommand.matches(new String[]{}));
        assertEquals(SvgToIcoConverter.FLAG, SvgCommand.FLAG, "开关只有一处定义");
    }

    @Test
    @DisplayName("菜单挂载的扩展名与转换器能力完全一致")
    void extensionsMatchConverter() {
        assertEquals(List.of(".svg", ".svgz"), SvgCommand.extensions());
        assertEquals(SvgToIcoConverter.extensions(), SvgCommand.extensions());
    }

    @Test
    @DisplayName("输出路径：同目录同名换 .ico，重名不覆盖")
    void derivesTargetPath(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("logo.svg");
        Files.writeString(source, "<svg/>");
        assertEquals(dir.resolve("logo.ico"), SvgCommand.targetOf(source));

        Files.writeString(dir.resolve("logo.ico"), "占用");
        assertEquals(dir.resolve("logo(1).ico"), SvgCommand.targetOf(source));
    }

    @Test
    @DisplayName("大写扩展名、.svgz、没有扩展名都不影响命名")
    void handlesOddNames(@TempDir Path dir) {
        assertEquals(dir.resolve("LOGO.ico"),
                SvgCommand.targetOf(dir.resolve("LOGO.SVG")));
        assertEquals(dir.resolve("logo.ico"),
                SvgCommand.targetOf(dir.resolve("logo.svgz")));
        assertEquals(dir.resolve("README.ico"),
                SvgCommand.targetOf(dir.resolve("README")));
    }
}
