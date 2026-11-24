package com.daliwan.tool.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class IcoEncoderTest {

    /** 造一张纯色的 PNG，边长任意。 */
    private static byte[] solidPng(int size, int argb) {
        int[] pixels = new int[size * size];
        java.util.Arrays.fill(pixels, argb);
        return PngEncoder.encode(pixels, size, size);
    }

    @Test
    @DisplayName("ICO 头：保留值为 0、类型为 1、条目数正确")
    void writesHeader() {
        byte[] png16 = solidPng(16, 0xFF112233);
        byte[] png32 = solidPng(32, 0xFF445566);
        byte[] ico = IcoEncoder.encode(List.of(
                new IcoEncoder.Image(16, png16),
                new IcoEncoder.Image(32, png32)));

        ByteBuffer b = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0, b.getShort(), "idReserved");
        assertEquals(1, b.getShort(), "idType = 图标");
        assertEquals(2, b.getShort(), "idCount");
        assertEquals(6 + 16 * 2 + png16.length + png32.length,
                ico.length, "总长 = 头 + 目录 + 两段 PNG");
    }

    @Test
    @DisplayName("目录项字段全部按小端写，256 写成 0")
    void writesDirectoryEntries() {
        byte[] png16 = solidPng(16, 0xFF000000);
        byte[] png256 = solidPng(256, 0xFF000000);
        byte[] ico = IcoEncoder.encode(List.of(
                new IcoEncoder.Image(16, png16),
                new IcoEncoder.Image(256, png256)));

        ByteBuffer b = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN);
        b.getShort();
        b.getShort();
        assertEquals(2, b.getShort());

        assertEquals(16, b.get() & 0xFF, "bWidth");
        assertEquals(16, b.get() & 0xFF, "bHeight");
        assertEquals(0, b.get() & 0xFF, "bColorCount");
        assertEquals(0, b.get() & 0xFF, "bReserved");
        assertEquals(1, b.getShort(), "wPlanes");
        assertEquals(32, b.getShort(), "wBitCount");
        assertEquals(png16.length, b.getInt(), "bytesInRes");
        assertEquals(6 + 32, b.getInt(), "第一项数据紧跟目录");

        assertEquals(0, b.get() & 0xFF, "256 在 BYTE 里写 0（bWidth）");
        assertEquals(0, b.get() & 0xFF, "256 在 BYTE 里写 0（bHeight）");
        b.get();
        b.get();
        assertEquals(1, b.getShort());
        assertEquals(32, b.getShort());
        assertEquals(png256.length, b.getInt());
        assertEquals(6 + 32 + png16.length, b.getInt(), "第二项偏移接着第一项数据");
    }

    @Test
    @DisplayName("数据区里的 PNG 能被 ImageIO 读回，尺寸与颜色都对")
    void embeddedPngsAreDecodable() throws Exception {
        byte[] png16 = solidPng(16, 0xFFE74C3C);
        byte[] png48 = solidPng(48, 0xFF2D7FF9);
        byte[] ico = IcoEncoder.encode(List.of(
                new IcoEncoder.Image(16, png16),
                new IcoEncoder.Image(48, png48)));

        List<byte[]> payloads = extract(ico);
        assertEquals(2, payloads.size());
        assertArrayEquals(png16, payloads.get(0));
        assertArrayEquals(png48, payloads.get(1));

        BufferedImage first = ImageIO.read(new ByteArrayInputStream(payloads.get(0)));
        assertEquals(16, first.getWidth());
        assertEquals(16, first.getHeight());
        assertEquals(0xFFE74C3C, first.getRGB(8, 8));

        BufferedImage second = ImageIO.read(new ByteArrayInputStream(payloads.get(1)));
        assertEquals(48, second.getWidth());
        assertEquals(0xFF2D7FF9, second.getRGB(24, 24));
    }

    @Test
    @DisplayName("单条目也能编码（数据从 22 字节处开始）")
    void singleImageWorks() throws Exception {
        byte[] png = solidPng(64, 0xFF000000);
        byte[] ico = IcoEncoder.encode(List.of(new IcoEncoder.Image(64, png)));
        List<byte[]> payloads = extract(ico);
        assertEquals(1, payloads.size());
        assertEquals(64, ImageIO.read(new ByteArrayInputStream(payloads.get(0))).getWidth());
        assertEquals(6 + 16 + png.length, ico.length);
    }

    @Test
    @DisplayName("空清单、超范围尺寸、非 PNG 数据都直接拒绝")
    void rejectsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> IcoEncoder.encode(List.of()));
        assertThrows(IllegalArgumentException.class, () -> IcoEncoder.encode(null));
        assertThrows(IllegalArgumentException.class,
                () -> new IcoEncoder.Image(0, solidPng(16, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> new IcoEncoder.Image(257, solidPng(16, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> new IcoEncoder.Image(16, new byte[]{1, 2, 3}));
        assertThrows(IllegalArgumentException.class,
                () -> new IcoEncoder.Image(16, null));
    }

    /** 按 ICO 目录把每段 PNG 字节抠出来，等于用另一条路径复核编码结果。 */
    public static List<byte[]> extract(byte[] ico) {
        ByteBuffer b = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN);
        b.getShort();
        b.getShort();
        int count = b.getShort() & 0xFFFF;
        int[] lengths = new int[count];
        int[] offsets = new int[count];
        for (int i = 0; i < count; i++) {
            b.get();
            b.get();
            b.get();
            b.get();
            b.getShort();
            b.getShort();
            lengths[i] = b.getInt();
            offsets[i] = b.getInt();
        }
        List<byte[]> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            assertTrue(offsets[i] + lengths[i] <= ico.length, "数据区越界");
            result.add(java.util.Arrays.copyOfRange(ico, offsets[i], offsets[i] + lengths[i]));
        }
        return result;
    }
}
