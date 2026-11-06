import com.daliwan.tool.core.doc.PdfToImageConverter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 转图片的肉眼自检：造一份三页 PDF 与一份单页 PDF，各转一遍，打印落点。
 *
 * <p>临时探针，验证完即删。
 */
public class PdfImageProbe {

    public static void main(String[] args) throws Exception {
        Path dir = Path.of("build/verify/pdf-image");
        Files.createDirectories(dir);

        Path many = createPdf(dir, "三页样本.pdf", 3);
        PdfToImageConverter.Result manyResult = PdfToImageConverter.convert(many);
        System.out.println("[多页] 目录=" + manyResult.directory() + " 张数=" + manyResult.images().size());
        for (Path image : manyResult.images()) {
            System.out.println("        " + image.getFileName() + " " + Files.size(image) + " 字节");
        }
        System.out.println("[多页] 展示路径=" + manyResult.displayPath());

        Path single = createPdf(dir, "单页样本.pdf", 1);
        PdfToImageConverter.Result singleResult = PdfToImageConverter.convert(single);
        System.out.println("[单页] 目录=" + singleResult.directory()
                + " 图=" + singleResult.images().get(0).getFileName()
                + " " + Files.size(singleResult.images().get(0)) + " 字节");

        // 再转一次，确认不会覆盖上一次的结果
        PdfToImageConverter.Result again = PdfToImageConverter.convert(many);
        System.out.println("[重转] 新目录=" + again.directory());
    }

    /** 造一份 pages 页的 PDF：每页一个方框加一行醒目的页码。 */
    private static Path createPdf(Path dir, String name, int pages) throws Exception {
        Path file = dir.resolve(name);
        try (PDDocument document = new PDDocument()) {
            for (int i = 1; i <= pages; i++) {
                PDPage page = new PDPage(new PDRectangle(595, 842));
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.setLineWidth(4);
                    content.addRect(40, 40, 515, 762);
                    content.stroke();
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 96);
                    content.newLineAtOffset(150, 380);
                    content.showText("PDF PAGE " + i);
                    content.endText();
                }
            }
            document.save(file.toFile());
        }
        return file;
    }
}
