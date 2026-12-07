import cn.izis.izisbridge.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;

class SavedProbe {
    public static void main(String[] args) throws Exception {
        var record = new JSONObject(Files.readString(Path.of(args[0])));
        var root = StudyGameKt.readSgf(record.getString("sgf")).get(0);
        var original = StudyGameKt.readSgf(Files.readAllBytes(Path.of(args[1]))).get(0);
        int expected = Integer.parseInt(args[2]);
        int positions = 0, otherNodes = 0, size = new StudyGame(root).getSize();
        for (var it = root.flow().iterator(); it.hasNext();) {
            var node = it.next();
            var results = node.values("IZISAI");
            boolean main = node.path().stream().allMatch(index -> index == 0);
            if (!main) otherNodes++;
            if (results.size() != (main ? 1 : 0)) throw new AssertionError("Wrong result count at " + node.path());
            for (String raw : results) {
                var value = new JSONObject(raw);
                var settings = value.getJSONObject("settings");
                var game = new StudyGame(root);
                var pos = game.position(node);
                if (value.getInt("turnNumber") != pos.getMoves().size()) throw new AssertionError("Wrong engine turn");
                if (!value.getString("engine").equals("Local KataGo") || !value.getString("providerEngine").equals("KataGo") ||
                    !value.getString("model").endsWith("lionffen.txt.gz") ||
                    settings.getInt("maxVisits") != 64 || !settings.getString("rules").equals("japanese") ||
                    settings.getDouble("komi") != game.getKomi() ||
                    !value.getJSONObject("rootInfo").getString("currentPlayer").equals(pos.getNext() == 1 ? "B" : "W") ||
                    value.getJSONArray("policy").length() != size * size + 1 ||
                    value.getJSONArray("ownership").length() != size * size ||
                    value.getJSONObject("rootInfo").getInt("visits") <= 0) throw new AssertionError("Wrong analysis content");
                positions++;
            }
            node.getProperties().remove("IZISAI");
        }
        if (positions != expected) throw new AssertionError("Unexpected positions " + positions);
        if (!StudyGameKt.sgf(original, Set.of()).equals(StudyGameKt.sgf(root, Set.of())))
            throw new AssertionError("Historical SGF content changed");
        System.out.printf("PASS: %d generated evaluations on matching main-line turns, %d alternate nodes without generated results, original SGF preserved%n",
            positions, otherNodes);
    }
}
