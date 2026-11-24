import com.daliwan.tool.util.PngEncoder;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 探针：读一份 ICO，打印目录并把里面每档尺寸的 PNG 拼成一张预览图。
 * 用来肉眼核对 SVG→ICO 的渲染质量（透明边、渐变、描边、小尺寸清晰度）。
 */
public class IcoPreview {

    public static void main(String[] args) throws Exception {
        Path ico = Path.of(args[0]);
        Path out = Path.of(args[1]);
        byte[] data = Files.readAllBytes(ico);

        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int reserved = b.getShort();
        int type = b.getShort();
        int count = b.getShort();
        System.out.println("ICO reserved=" + reserved + " type=" + type + " count=" + count
                + " bytes=" + data.length);

        int[] widths = new int[count];
        int[] lengths = new int[count];
        int[] offsets = new int[count];
        for (int i = 0; i < count; i++) {
            widths[i] = b.get() & 0xFF;
            b.get();
            b.get();
            b.get();
            b.getShort();
            b.getShort();
            lengths[i] = b.getInt();
            offsets[i] = b.getInt();
        }

        List<BufferedImage> images = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            byte[] png = java.util.Arrays.copyOfRange(data, offsets[i], offsets[i] + lengths[i]);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            int w = widths[i] == 0 ? 256 : widths[i];
            System.out.println("  entry " + i + ": " + w + "x" + image.getHeight()
                    + " pngBytes=" + lengths[i] + " corner="
                    + Integer.toHexString(image.getRGB(0, 0)));
            images.add(image);
        }

        int gap = 12;
        int totalWidth = 20;
        for (BufferedImage image : images) {
            totalWidth += image.getWidth() + gap;
        }
        int baseline = 290;
        BufferedImage canvas = new BufferedImage(totalWidth + 20, 340, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        g.setColor(new Color(0xEE, 0xEE, 0xEE));
        g.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));

        int x = 20;
        for (int i = 0; i < images.size(); i++) {
            BufferedImage image = images.get(i);
            int y = baseline - image.getHeight();
            g.drawImage(image, x, y, null);
            // 尺寸标签画在图标正下方
            g.setColor(new Color(0x33, 0x33, 0x33));
            String label = (widths[i] == 0 ? 256 : widths[i]) + "";
            g.drawString(label, x + image.getWidth() / 2 - g.getFontMetrics().stringWidth(label) / 2,
                    baseline + 20);
            x += image.getWidth() + gap;
        }
        g.dispose();

        int[] pixels = canvas.getRGB(0, 0, canvas.getWidth(), canvas.getHeight(), null, 0,
                canvas.getWidth());
        PngEncoder.write(out, pixels, canvas.getWidth(), canvas.getHeight());
        System.out.println("preview -> " + out);
    }
}
