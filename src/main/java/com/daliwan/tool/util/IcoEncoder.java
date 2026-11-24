package com.daliwan.tool.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * ICO 容器编码器：把一组不同尺寸的 PNG 打进一个 {@code .ico} 文件。
 *
 * <p>为什么手写而不引第三方 ICO 插件：ICO 的容器本身只有「6 字节头 + 每项 16 字节目录」
 * 这点结构，图像数据从 Windows Vista 起就允许直接塞 PNG（不必再拼 BMP DIB + AND 掩码），
 * 而 PNG 编码项目里已有 {@link PngEncoder}。手写一百行就能换来零新增依赖、
 * 行为完全可控——对这个卡着体积红线的项目比引一个 imageio 插件划算。
 *
 * <p>格式（全部小端序）：
 * <pre>
 * ICONDIR    : reserved(2)=0, type(2)=1, count(2)=N
 * 目录项 × N : width(1), height(1), colorCount(1)=0, reserved(1)=0,
 *             planes(2)=1, bitCount(2)=32, bytesInRes(4), imageOffset(4)
 * 数据区     : 依次存放每项的 PNG 字节
 * </pre>
 *
 * <p>宽高那两个字节是 {@code BYTE}，256 装不下，按规范写 0 表示 256。
 *
 * <p><b>兼容性边界</b>：PNG 条目要 Vista 及以上才认（XP 及少数老的图标编译器只认
 * BMP DIB）。本工具面向 Windows 10/11，现代浏览器与 Electron / .NET 也都能读，
 * 所以统一用 PNG；代价是文件比 BMP 条目小得多。
 */
public final class IcoEncoder {

    private static final byte[] PNG_SIGNATURE = {
            (byte) 0x89, 'P', 'N', 'G', '\r', '\n', (byte) 0x1A, '\n'
    };

    /** ICO 目录项固定 16 字节，头部固定 6 字节。 */
    private static final int HEADER_BYTES = 6;
    private static final int ENTRY_BYTES = 16;

    private IcoEncoder() {
    }

    /**
     * 一张图标。
     *
     * @param size 边长（1~256），256 在目录里写成 0
     * @param png  已编码好的 PNG 字节，必须带 PNG 签名
     */
    public record Image(int size, byte[] png) {
        public Image {
            if (size < 1 || size > 256) {
                throw new IllegalArgumentException("ICO 尺寸只能是 1~256，收到 " + size);
            }
            if (png == null || png.length < PNG_SIGNATURE.length || !startsWithPng(png)) {
                throw new IllegalArgumentException("ICO 条目必须是完整的 PNG 数据");
            }
        }

        private static boolean startsWithPng(byte[] data) {
            for (int i = 0; i < PNG_SIGNATURE.length; i++) {
                if (data[i] != PNG_SIGNATURE[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    /** 编码成 ICO 字节；条目顺序原样保留（一般按尺寸从小到大）。 */
    public static byte[] encode(List<Image> images) {
        if (images == null || images.isEmpty()) {
            throw new IllegalArgumentException("ICO 至少要有一张图");
        }
        if (images.size() > 255) {
            throw new IllegalArgumentException("ICO 最多 255 个条目");
        }

        long offset = HEADER_BYTES + (long) ENTRY_BYTES * images.size();
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(offset + 4096, 1 << 20));
        u16(out, 0);                 // idReserved
        u16(out, 1);                 // idType = 1（图标；2 是光标）
        u16(out, images.size());     // idCount

        for (Image image : images) {
            int dimension = image.size() == 256 ? 0 : image.size();
            out.write(dimension);    // bWidth
            out.write(dimension);    // bHeight
            out.write(0);            // bColorCount：0 表示 ≥256 色
            out.write(0);            // bReserved
            u16(out, 1);             // wPlanes
            u16(out, 32);            // wBitCount：32 位带 alpha
            u32(out, image.png().length);
            u32(out, offset);
            offset += image.png().length;
        }
        for (Image image : images) {
            out.writeBytes(image.png());
        }
        return out.toByteArray();
    }

    /** 编码并写入文件。 */
    public static void write(Path file, List<Image> images) throws IOException {
        Files.write(file, encode(images));
    }

    /** 小端 16 位。 */
    private static void u16(ByteArrayOutputStream out, int value) {
        out.write(value & 0xFF);
        out.write((value >>> 8) & 0xFF);
    }

    /** 小端 32 位，用 long 接住避免有符号溢出时的误判。 */
    private static void u32(ByteArrayOutputStream out, long value) {
        out.write((int) (value & 0xFF));
        out.write((int) ((value >>> 8) & 0xFF));
        out.write((int) ((value >>> 16) & 0xFF));
        out.write((int) ((value >>> 24) & 0xFF));
    }
}
