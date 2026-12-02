package com.daliwan.tool.core.doc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 调色板量化：色数受控、黑白受保护、彩色不丢。
 *
 * <p>断言不比对具体像素值（量化结果与统计顺序有关），只看可解释的性质。
 */
class ImageQuantizerTest {

    /** 白底 + 黑字 + 一小块红章：典型的「文档带一点彩色」。 */
    private BufferedImage documentWithStamp() {
        int width = 400;
        int height = 300;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.setColor(Color.BLACK);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.PLAIN, 14));
        for (int i = 0; i < 10; i++) {
            g.drawString("sample text line " + i, 20, 30 + i * 24);
        }
        // 红色印章只占很小一块，按像素数切分时最容易被吞掉
        g.setColor(new Color(200, 30, 40));
        g.fillOval(280, 200, 90, 90);
        g.dispose();
        return image;
    }

    @Test
    @DisplayName("调色板项数不超过请求值，且总留出黑与白")
    void paletteHonoursLimit() {
        ImageQuantizer.Palette palette = ImageQuantizer.build(documentWithStamp(), 16);

        assertTrue(palette.palette().length <= 16, "色数不能超过请求值");
        assertEquals(0x000000, palette.palette()[palette.blackIndex()], "黑必须是纯黑");
        assertEquals(0xFFFFFF, palette.palette()[palette.whiteIndex()], "白必须是纯白");
    }

    @Test
    @DisplayName("白底与黑字落到固定黑白项，不参与最近色搜索")
    void mapsWhiteAndBlackExactly() {
        ImageQuantizer.Palette palette = ImageQuantizer.build(documentWithStamp(), 16);

        assertEquals(palette.whiteIndex(), palette.indexOf(0xFFFFFF));
        assertEquals(palette.whiteIndex(), palette.indexOf(0xFEFEFE));
        assertEquals(palette.blackIndex(), palette.indexOf(0x000000));
    }

    @Test
    @DisplayName("面积很小的彩色块也能分到调色板名额（加权生效）")
    void keepsSmallColorArea() {
        ImageQuantizer.Palette palette = ImageQuantizer.build(documentWithStamp(), 16);

        boolean hasRed = false;
        for (int rgb : palette.palette()) {
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            if (r > 120 && r - g > 60 && r - b > 60) {
                hasRed = true;
                break;
            }
        }
        assertTrue(hasRed, "红色印章应当有对应的调色板项");

        int index = palette.indexOf(0xC81E28);
        int rgb = palette.palette()[index];
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        assertTrue(r - g > 40, "印章像素映射后仍应是红的，实际 " + Integer.toHexString(rgb));
    }

    @Test
    @DisplayName("中性灰落在固定灰阶上，档位数等于设定值")
    void mapsNeutralGreyToRamp() {
        ImageQuantizer.Palette palette = ImageQuantizer.build(documentWithStamp(), 32);

        // 8 档灰阶：0 黑、255 白、中间均匀分布
        int greySteps = 0;
        for (int i = 0; i < palette.palette().length; i++) {
            int rgb = palette.palette()[i];
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;
            if (r == g && g == b && i < 8) {
                greySteps++;
            }
        }
        assertEquals(8, greySteps, "前 8 项应是固定灰阶");

        int mid = palette.indexOf(0x808080);
        assertTrue(mid < 8, "中性灰应落在灰阶段内");
        int mapped = palette.palette()[mid] & 0xFF;
        assertTrue(Math.abs(mapped - 0x80) <= 40, "映射后仍是中等灰，实际 " + Integer.toHexString(mapped));
    }
}
