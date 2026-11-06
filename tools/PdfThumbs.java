import com.daliwan.tool.core.doc.PdfToImageConverter;
import java.nio.file.Path;

/** 把 PDF 逐页渲染成 PNG，用于肉眼核对排版。 */
public class PdfThumbs {
    public static void main(String[] args) throws Exception {
        PdfToImageConverter.Result result = PdfToImageConverter.convert(Path.of(args[0]), 60);
        System.out.println(result.directory() + " -> " + result.images().size() + " pages");
    }
}
