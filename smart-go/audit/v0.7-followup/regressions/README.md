# Follow-up probes

## AI-02

Set `KOTLIN_LIB` to the Kotlin 2.3.21 compiler's lib directory and `JSON_JAR` to the org.json 20240303 JAR. Run `bash run-ai02.sh f45c778` for the expected pass and `bash run-ai02.sh 94db334` for the expected assertion failure. Run both from any working directory.

## Archive and SGF

Build the 0.7 Android JVM classes. Put the Gradle-generated `app/build/intermediates/runtime_app_classes_jar/debug/bundleDebugClassesToRuntimeJar/classes.jar`, Kotlin stdlib and org.json on `PRODUCTION_CLASSPATH`. The probe does not need Android runtime stubs.

```bash
javac -cp "$PRODUCTION_CLASSPATH" -d /tmp/smart-go-probes CorpusProbe.java
java -cp "/tmp/smart-go-probes:$PRODUCTION_CLASSPATH" CorpusProbe sgf game.sgf EUC-KR
java -cp "/tmp/smart-go-probes:$PRODUCTION_CLASSPATH" CorpusProbe archive games.tgz
```

Generate the four minimal multibyte cases and check each with the specified charset. The expected failures appear in the [encoding evidence](../evidence/sgf-encoding-results.txt).

```python
from pathlib import Path

cases = [("Shift_JIS", "表"), ("Shift_JIS", "ゾ"), ("Big5", "許"), ("GBK", "乗")]
for charset, text in cases:
    sgf = f"(;FF[4]CA[{charset}]SZ[9]C[{text}];B[aa])"
    Path(f"{charset}-{ord(text)}.sgf").write_bytes(sgf.encode(charset))
```

The [technical report](../TECHNICAL_FOLLOWUP.md) links to the original public samples. For transcoded variants use a strict decoder and encoder and change the root `CA` to the destination charset. The Fox originals intentionally have no `CA`.

## Saved main-line review

Compile `SavedProbe.java` with the same production classpath. Pass a copied **disposable** Library record JSON, the original SGF and the expected main-line count. This probe expects the follow-up's Local KataGo model and 64-visit setup.

```bash
javac -cp "$PRODUCTION_CLASSPATH" -d /tmp/smart-go-probes SavedProbe.java
java -cp "/tmp/smart-go-probes:$PRODUCTION_CLASSPATH" SavedProbe saved-record.json original.sgf 326
```
