package com.daliwan.tool.core;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;

import java.awt.image.BufferedImage;
import java.nio.file.Path;

/**
 * EXIF 方向（Orientation）的读取与应用。
 *
 * <p>单独抽出来是因为好几个地方都要用：去元信息重编码时要把方向烘进像素（否则整段
 * EXIF 删掉后手机照片会横躺），图片压缩重编码 JPEG 同样会丢掉 EXIF，也要显式转正。
 */
public final class ImageOrientation {

    private ImageOrientation() {
    }

    /** 用 metadata-extractor 取方向标记；读不到一律当 1（不旋转）。 */
    public static int read(Path file) {
        try {
            Metadata metadata = ImageMetadataReader.readMetadata(file.toFile());
            ExifIFD0Directory directory = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (directory != null && directory.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
                int value = directory.getInt(ExifIFD0Directory.TAG_ORIENTATION);
                return value >= 1 && value <= 8 ? value : 1;
            }
        } catch (Exception ignored) {
            // 解析失败说明本来就没有可用的方向标记
        }
        return 1;
    }

    /**
     * 按 EXIF 方向把像素摆正。
     *
     * <p>逐个像素搬运而不是用 Graphics2D 叠加变换，避免重绘时被插值糊掉边缘。
     */
    public static BufferedImage apply(BufferedImage source, int orientation) {
        int width = source.getWidth();
        int height = source.getHeight();
        boolean swap = orientation >= 5;
        int targetWidth = swap ? height : width;
        int targetHeight = swap ? width : height;
        int type = source.getType() == BufferedImage.TYPE_CUSTOM
                ? BufferedImage.TYPE_INT_ARGB : source.getType();
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, type);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int dx;
                int dy;
                switch (orientation) {
                    case 2 -> {
                        dx = width - 1 - x;
                        dy = y;
                    }
                    case 3 -> {
                        dx = width - 1 - x;
                        dy = height - 1 - y;
                    }
                    case 4 -> {
                        dx = x;
                        dy = height - 1 - y;
                    }
                    case 5 -> {
                        dx = y;
                        dy = x;
                    }
                    case 6 -> {
                        dx = height - 1 - y;
                        dy = x;
                    }
                    case 7 -> {
                        dx = height - 1 - y;
                        dy = width - 1 - x;
                    }
                    case 8 -> {
                        dx = y;
                        dy = width - 1 - x;
                    }
                    default -> {
                        dx = x;
                        dy = y;
                    }
                }
                target.setRGB(dx, dy, source.getRGB(x, y));
            }
        }
        return target;
    }
}
