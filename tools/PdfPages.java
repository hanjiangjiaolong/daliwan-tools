import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import java.io.File;

public class PdfPages {
    public static void main(String[] args) throws Exception {
        for (String path : args) {
            try (PDDocument doc = Loader.loadPDF(new File(path))) {
                System.out.println(new File(path).getName() + " -> pages=" + doc.getNumberOfPages()
                        + " size=" + doc.getPage(0).getMediaBox().getWidth() + "x"
                        + doc.getPage(0).getMediaBox().getHeight());
            }
        }
    }
}
