import os
import tempfile

os.environ.setdefault("KIVY_HOME", os.path.join(tempfile.gettempdir(), "izis-test-kivy"))
os.environ.setdefault("KIVY_NO_CONSOLELOG", "1")
