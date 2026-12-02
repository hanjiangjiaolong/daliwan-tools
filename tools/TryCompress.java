import com.daliwan.tool.core.doc.ImageCompressConverter;

import java.nio.file.Files;
import java.nio.file.Path;

public class TryCompress {
    public static void main(String[] args) throws Exception {
        Path source = Path.of(args[0]);
        for (String name : args[1].split(",")) {
            ImageCompressConverter.Level level = ImageCompressConverter.Level.parse(name);
            long start = System.currentTimeMillis();
            ImageCompressConverter.Result result = ImageCompressConverter.convert(source, level);
            long ms = System.currentTimeMillis() - start;
            if (result.compressed()) {
                System.out.printf("%-7s -> %s  %d KB -> %d KB  (-%d%%)  %d ms%n",
                        level, result.output().getFileName(), result.originalBytes() / 1024,
                        result.compressedBytes() / 1024, result.savedPercent(), ms);
                Path rename = Path.of(args[2], source.getFileName().toString().replaceAll("\\.[^.]+$", "")
                        + "-" + level.name().toLowerCase() + ".png");
                Files.deleteIfExists(rename);
                Files.move(result.output(), rename);
                System.out.println("   moved to " + rename);
            } else {
                System.out.printf("%-7s -> 压不动（%d KB vs %d KB）%n", level,
                        result.compressedBytes() / 1024, result.originalBytes() / 1024);
            }
        }
    }
}
