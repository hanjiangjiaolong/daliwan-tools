import com.daliwan.tool.core.doc.XlsxRebuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** 用带水印过滤的重建器转一份 PDF，打印判定结果与耗时。 */
public final class XlsxRebuild {

    public static void main(String[] args) throws Exception {
        Path pdf = Paths.get(args[0]);
        Path out = Paths.get(args[1]);
        Files.deleteIfExists(out);
        long start = System.currentTimeMillis();
        XlsxRebuilder.Outcome outcome = XlsxRebuilder.convert(pdf, out, XlsxRebuilder.Settings.defaults());
        long ms = System.currentTimeMillis() - start;
        System.out.println("页数=" + outcome.pages()
                + " 水印字号=" + outcome.watermarkSizes()
                + " 剔除字符=" + outcome.removedChars() + "/" + outcome.totalChars()
                + " 合并折行=" + outcome.mergedRows()
                + " 耗时=" + ms + "ms"
                + " 大小=" + Files.size(out) + "B");
    }
}
