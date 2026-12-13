"""One-shot comparison dialog. Exit successfully only on an explicit match."""
import sys
import tkinter as tk
from pathlib import Path
from tkinter import messagebox


def main():
    language = Path(".izis-language")
    chinese = language.exists() and language.read_text().strip() == "2"
    code = sys.stdin.readline().strip()
    if len(code) != 8 or not code.isdecimal():
        return False
    root = tk.Tk()
    root.withdraw()
    root.attributes("-topmost", True)
    question = ("棋盘请求连接。\n\n请核对棋盘上的数字。只有刚才是你发起连接，且两边数字一致时，才选择“是”。"
                if chinese else "Allow this board to connect?\n\nChoose Yes only if you just requested a connection and your board shows the same number.")
    return messagebox.askyesno("IZIS Open Companion", question + f"\n\n{code[:4]}  {code[4:]}",
                               default="no", parent=root)


if __name__ == "__main__":
    sys.exit(0 if main() else 1)
