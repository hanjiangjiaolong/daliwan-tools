import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;
import com.daliwan.tool.util.PngEncoder;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 探针：确认 jsvg 2.2.0 的 render(Component, Graphics2D, ViewBox) 语义。
 * 重点看非正方形 SVG 传正方形 ViewBox 时是等比居中还是被拉伸。
 */
public class SvgProbe {

    private static final String SQUARE =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 64 64\" width=\"64\" height=\"64\">"
                    + "<rect x=\"2\" y=\"2\" width=\"60\" height=\"60\" rx=\"14\" fill=\"#2d7ff9\"/>"
                    + "<circle cx=\"32\" cy=\"32\" r=\"15\" fill=\"#ffffff\"/>"
                    + "<path d=\"M24 32l6 6 12-12\" stroke=\"#2d7ff9\" stroke-width=\"4\" "
                    + "fill=\"none\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/>"
                    + "</svg>";

    private static final String WIDE =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 100\">"
                    + "<rect x=\"0\" y=\"0\" width=\"200\" height=\"100\" fill=\"#e74c3c\"/>"
                    + "<circle cx=\"100\" cy=\"50\" r=\"40\" fill=\"#f1c40f\"/>"
                    + "</svg>";

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        Files.createDirectories(dir);

        probe(dir, "square", SQUARE, 64);
        probe(dir, "wide-plain", WIDE, 64);
        probe(dir, "wide-fit", WIDE, 64, true);
    }

    private static void probe(Path dir, String name, String svg, int size) throws Exception {
        probe(dir, name, svg, size, false);
    }

    private static void probe(Path dir, String name, String svg, int size, boolean manualFit)
            throws Exception {
        Path source = dir.resolve(name + ".svg");
        Files.writeString(source, svg);

        SVGDocument document = new SVGLoader().load(
                source.toUri().toURL(), LoaderContext.createDefault());
        System.out.println("PROBE " + name + " size=" + document.size()
                + " viewBox=" + document.viewBox());

        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC);

        ViewBox box;
        if (manualFit) {
            float w = (float) document.size().getWidth();
            float h = (float) document.size().getHeight();
            float scale = Math.min(size / w, size / h);
            float dw = w * scale;
            float dh = h * scale;
            box = new ViewBox((size - dw) / 2, (size - dh) / 2, dw, dh);
            System.out.println("PROBE " + name + " manualFit=" + box);
        } else {
            box = new ViewBox(0, 0, size, size);
        }
        document.render(null, g, box);
        g.dispose();

        int[] pixels = image.getRGB(0, 0, size, size, null, 0, size);
        Path out = dir.resolve(name + ".png");
        PngEncoder.write(out, pixels, size, size);
        System.out.println("PROBE " + name + " cornerAlpha="
                + ((pixels[0] >>> 24) & 0xFF) + " centerArgb="
                + Integer.toHexString(pixels[size / 2 * size + size / 2])
                + " -> " + out);
        // 采样：判断红色矩形到底铺满正方形，还是等比缩放后上下留透明边
        System.out.println("PROBE " + name + " samples "
                + "TL=" + hex(image.getRGB(0, 0))
                + " TR=" + hex(image.getRGB(size - 1, 0))
                + " midTop=" + hex(image.getRGB(size / 2, 2))
                + " midLeft=" + hex(image.getRGB(2, size / 2))
                + " C=" + hex(image.getRGB(size / 2, size / 2))
                + " BL=" + hex(image.getRGB(0, size - 1)));
        int firstOpaqueRow = -1;
        int lastOpaqueRow = -1;
        for (int y = 0; y < size; y++) {
            boolean any = false;
            for (int x = 0; x < size; x++) {
                if ((image.getRGB(x, y) >>> 24) != 0) {
                    any = true;
                    break;
                }
            }
            if (any) {
                if (firstOpaqueRow < 0) {
                    firstOpaqueRow = y;
                }
                lastOpaqueRow = y;
            }
        }
        System.out.println("PROBE " + name + " opaqueRows=" + firstOpaqueRow + ".." + lastOpaqueRow);
    }

    private static String hex(int argb) {
        return String.format("%08x", argb);
    }
}
