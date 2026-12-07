import cn.izis.izisbridge.*;
import java.nio.file.*;
import java.nio.charset.*;
import java.io.*;
import java.util.*;
import kotlin.Unit;

class CorpusProbe {
    public static void main(String[] args) throws Exception {
        if (args[0].equals("archive")) {
            int[] accepted = {0};
            try (var stream = Files.newInputStream(Path.of(args[1]))) {
                HistoricalArchiveKt.readHistoricalArchive(stream, () -> Unit.INSTANCE,
                    512L * 1024 * 1024, 100000, bytes -> { accepted[0]++; return Unit.INSTANCE; });
                System.out.printf("PASS: %d SGF members%n", accepted[0]);
            } catch (IllegalArgumentException ex) {
                System.out.printf("REJECT: %s (%d SGF callbacks before rejection)%n", ex.getMessage(), accepted[0]);
                System.exit(2);
            }
            return;
        }
        byte[] raw = Files.readAllBytes(Path.of(args[1]));
        String decoded = Charset.forName(args[2]).newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString();
        List<StudyNode> expected = StudyGameKt.readSgf(decoded.replaceFirst("^\\uFEFF", ""));
        List<StudyNode> actual;
        try {
            actual = StudyGameKt.readSgf(raw);
        } catch (IllegalArgumentException ex) {
            System.out.printf("REJECT: %s%n", ex.getMessage());
            System.exit(2);
            return;
        }
        if (expected.size() != actual.size()) throw new AssertionError("Collection size");
        int count = 0;
        for (int i = 0; i < expected.size(); i++) {
            if (!treeValues(actual.get(i)).equals(treeValues(expected.get(i)))) {
                System.out.printf("MISMATCH: declared charset yields %d parsed nodes, raw-byte parser yields %d%n",
                    treeValues(expected.get(i)).size(), treeValues(actual.get(i)).size());
                System.exit(3);
            }
            var a = StudyGameKt.sgf(actual.get(i), Set.of());
            var e = StudyGameKt.sgf(expected.get(i), Set.of());
            if (!a.equals(e)) {
                System.out.println("MISMATCH: decoded tree/properties differ");
                System.exit(3);
            }
            if (!a.equals(StudyGameKt.sgf(StudyGameKt.readSgf(a.getBytes(StandardCharsets.UTF_8)).get(0), Set.of())))
                throw new AssertionError("UTF-8 round trip");
            for (var it = actual.get(i).flow().iterator(); it.hasNext();) {
                it.next();
                count++;
            }
        }
        System.out.printf("PASS: %s, %d trees, %d nodes%n", args[2], expected.size(), count);
    }

    private static List<List<Object>> treeValues(StudyNode root) {
        var result = new ArrayList<List<Object>>();
        for (var it = root.flow().iterator(); it.hasNext();) {
            StudyNode node = it.next();
            result.add(List.of(node.path(), node.getProperties()));
        }
        return result;
    }
}
