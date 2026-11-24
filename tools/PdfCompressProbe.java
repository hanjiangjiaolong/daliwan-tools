import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdfwriter.compress.CompressParameters;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * 压缩方案实测探针：同一份 PDF 分别走「无损重写 / 图片降采样 / 整页栅格化」，
 * 打印体积、耗时与页数，用来判断 PDFBox 到底能压多少。
 *
 * <p>用法：{@code PdfCompressProbe <src.pdf> <outDir>}
 */
public final class PdfCompressProbe {

    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        Files.createDirectories(outDir);

        long original = Files.size(source);
        int pages = pageCount(source);
        System.out.printf("SOURCE  %-28s %8.2f MB  %d pages%n", source.getFileName(), mb(original), pages);

        // A. 无损：对象流 + 流压缩重写，内容一个字节不动
        Path a = outDir.resolve("A-lossless.pdf");
        measure("A lossless(rewrite)", a, original, () -> {
            try (PDDocument doc = Loader.loadPDF(source.toFile())) {
                doc.save(a.toFile(), CompressParameters.DEFAULT_COMPRESSION);
            }
        });

        // B. 图片降采样到长边 1600px、JPEG 0.75（文字仍是矢量，可搜索）
        Path b = outDir.resolve("B-images.pdf");
        measure("B image<=1600 q75", b, original, () -> {
            try (PDDocument doc = Loader.loadPDF(source.toFile())) {
                Set<COSStream> seen = new HashSet<>();
                int changed = 0;
                for (PDPage page : doc.getPages()) {
                    changed += shrinkImages(doc, page.getResources(), seen);
                }
                doc.save(b.toFile(), CompressParameters.DEFAULT_COMPRESSION);
                System.out.println("        images replaced: " + changed);
            }
        });

        // C. 整页栅格化 150 DPI JPEG 0.75（文字变图片，不可搜索）
        Path c = outDir.resolve("C-raster150.pdf");
        measure("C raster 150dpi q75", c, original, () -> rasterize(source, c, 150, 0.75f));

        // D. 整页栅格化 100 DPI（传真/存档级）
        Path d = outDir.resolve("D-raster100.pdf");
        measure("D raster 100dpi q70", d, original, () -> rasterize(source, d, 100, 0.70f));
    }

    // ---------------------------------------------------------------- 方案 B

    /** 递归处理资源字典里的图像（含 Form XObject 内部），返回替换数量。 */
    private static int shrinkImages(PDDocument doc, PDResources resources, Set<COSStream> seen)
            throws IOException {
        if (resources == null) {
            return 0;
        }
        int changed = 0;
        for (COSName name : resources.getXObjectNames()) {
            PDXObject xobject = resources.getXObject(name);
            if (xobject instanceof PDImageXObject image) {
                if (!seen.add(image.getCOSObject())) {
                    continue;
                }
                int width = image.getWidth();
                int height = image.getHeight();
                if (Math.max(width, height) <= 1600) {
                    continue;
                }
                BufferedImage scaled = scale(image.getImage(), 1600);
                resources.put(name, JPEGFactory.createFromImage(doc, scaled, 0.75f));
                changed++;
            } else if (xobject instanceof PDFormXObject form) {
                changed += shrinkImages(doc, form.getResources(), seen);
            }
        }
        return changed;
    }

    private static BufferedImage scale(BufferedImage source, int maxEdge) {
        int width = source.getWidth();
        int height = source.getHeight();
        double ratio = Math.min(1.0, (double) maxEdge / Math.max(width, height));
        int targetW = Math.max(1, (int) Math.round(width * ratio));
        int targetH = Math.max(1, (int) Math.round(height * ratio));
        BufferedImage out = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(source, 0, 0, targetW, targetH, java.awt.Color.WHITE, null);
        g.dispose();
        return out;
    }

    // ---------------------------------------------------------------- 方案 C / D

    private static void rasterize(Path source, Path target, int dpi, float quality)
            throws IOException {
        try (PDDocument input = Loader.loadPDF(source.toFile());
             PDDocument output = new PDDocument()) {
            PDFRenderer renderer = new PDFRenderer(input);
            for (int i = 0; i < input.getNumberOfPages(); i++) {
                BufferedImage bitmap = renderer.renderImageWithDPI(i, dpi, ImageType.RGB);
                float widthPt = bitmap.getWidth() * 72f / dpi;
                float heightPt = bitmap.getHeight() * 72f / dpi;
                PDPage page = new PDPage(new PDRectangle(widthPt, heightPt));
                output.addPage(page);
                PDImageXObject image = JPEGFactory.createFromImage(output, bitmap, quality);
                try (PDPageContentStream content = new PDPageContentStream(output, page)) {
                    content.drawImage(image, 0, 0, widthPt, heightPt);
                }
            }
            output.save(target.toFile(), CompressParameters.DEFAULT_COMPRESSION);
        }
    }

    // ---------------------------------------------------------------- 工具

    private interface Task {
        void run() throws Exception;
    }

    private static void measure(String label, Path target, long original, Task task) {
        long started = System.nanoTime();
        try {
            task.run();
            long ms = (System.nanoTime() - started) / 1_000_000;
            long size = Files.size(target);
            System.out.printf("%-22s %8.2f MB  %5.1f%%  %5d ms%n",
                    label, mb(size), size * 100.0 / original, ms);
        } catch (Exception e) {
            System.out.printf("%-22s FAILED: %s%n", label, e);
        }
    }

    private static int pageCount(Path file) throws IOException {
        try (PDDocument doc = Loader.loadPDF(file.toFile())) {
            return doc.getNumberOfPages();
        }
    }

    private static double mb(long bytes) {
        return bytes / 1048576.0;
    }
}
