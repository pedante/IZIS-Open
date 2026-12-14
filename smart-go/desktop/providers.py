"""One-use HTTPS setup. Never pass a credential to a child process or a log."""
from contextlib import closing
import getpass
import hashlib
import http.client
import re
import ssl
import sys
import urllib.parse
import warnings

from board import tr
import manage


def hidden(prompt):
    if not sys.stdin.isatty():
        raise ValueError()
    with warnings.catch_warnings():
        warnings.simplefilter("error", getpass.GetPassWarning)
        return getpass.getpass(prompt).strip()


def board_certificate(host, port, confirm):
    # Collect only the public certificate. No setup path or application data yet.
    pem = ssl.get_server_certificate((host, port), timeout=8)
    leaf = ssl.PEM_cert_to_DER_cert(pem)
    print("SHA-256", hashlib.sha256(leaf).digest().hex(":").upper())
    if not confirm(tr("Does every pair match Advanced details on your board?", "与棋盘“高级详情”里的指纹逐组核对，是否完全一致？")):
        return None
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    # This one-use certificate identifies the board by its exact pin, not DNS.
    context.check_hostname = False
    context.load_verify_locations(cadata=pem)
    return context, leaf


def pinned_connection(host, port, context, leaf):
    connection = http.client.HTTPSConnection(host, port, context=context, timeout=10)
    connection.connect()
    if connection.sock.getpeercert(binary_form=True) != leaf:
        connection.close()
        raise ssl.SSLError()
    connection.auto_open = False
    return connection


def configure(provider, confirm, network_target):
    name = "Read19" if provider == "cloud" else "Kifubara"
    print(name, tr("· Cloud KataGo analysis", "· 云端 KataGo 分析"))
    if provider == "cloud":
        print(tr("Create an analysis key (kg_live_) or copy your KaTrain WSS URL.",
                 "创建分析密钥（kg_live_ 开头），或复制 KaTrain 专用 WSS 地址。"),
              tr("https://read19.com/en/developers", "https://read19.com/developers"))
    else:
        print(tr("Copy your personal KataGo WSS URL.", "复制个人 KataGo WSS 地址。"), "https://kifubara.app/katrain")
    cert = manage.profile() / "pairing/cert.pem"
    if not cert.is_file() or sys.version_info < (3, 10):
        return False
    print(tr("On your paired board open Connections → Advanced setup → Configure via phone → Advanced details.",
             "在已配对的棋盘上打开“连接 → 高级设置 → 用手机配置 → 高级详情”。"))
    link = hidden(tr("Board HTTPS setup link (hidden, Enter to skip): ", "棋盘 HTTPS 设置链接（不显示，回车跳过）："))
    if not link:
        return False
    match = re.fullmatch(r"https://([0-9.]+):([0-9]{1,5})(/setup/[0-9a-f-]{36})", link)
    if not match or int(match[2]) < 1024:
        raise ValueError()
    network_target(f"{match[1]}:{match[2]}")
    host, port = match[1], int(match[2])
    pin = board_certificate(host, port, confirm)
    if not pin:
        return False
    fingerprint = hashlib.sha256(ssl.PEM_cert_to_DER_cert(cert.read_text())).hexdigest()
    with closing(pinned_connection(host, port, *pin)) as conn:
        conn.request("GET", match[3])
        response = conn.getresponse()
        if response.status != 200 or response.getheader("IZIS-Computer") != fingerprint:
            raise ValueError()
    if not confirm(tr(f"Save {name} on this board? This replaces any saved {name} credential.",
                      f"在这台棋盘保存 {name} 吗？这会替换原有的 {name} 凭据。")):
        return False
    key = hidden(tr("Paste credential (hidden, Enter to skip): ", "粘贴凭据（不显示，回车跳过）："))
    if not key:
        return False
    with closing(pinned_connection(host, port, *pin)) as conn:
        body = urllib.parse.urlencode(dict(provider=provider, credential=key, replace="yes", computer=fingerprint))
        conn.request("POST", match[3], body, {"Content-Type": "application/x-www-form-urlencoded"})
        if conn.getresponse().status != 200:
            raise ValueError()
    print(tr("Saved. On the board choose Manage connection → Test connection. If rejected, check your key and allowance.",
             "已保存。在棋盘上选择“管理连接 → 测试连接”。若被拒绝，请检查密钥和剩余额度。"))
    return True


def offer(confirm, network_target):
    print(tr("Local KataGo needs no account. Online analysis is optional, requires a personal account and may cost money.",
             "本地 KataGo 无需账号。在线分析可选，需要个人账号，可能收费。"))
    later = tr("You can set this up later in Connections or installer menu 3 → 4 after pairing.",
               "配对后可随时在棋盘“连接”或安装菜单 3 → 4 中设置。")
    print(later)
    try:
        choice = input(tr("1. Read19    2. Kifubara    3. Both    4. Skip [4] ",
                          "1. Read19    2. Kifubara    3. 两者都设置    4. 暂时跳过 [4] ")).strip()
        for provider in {"1": ["cloud"], "2": ["kifubara"], "3": ["cloud", "kifubara"]}.get(choice, []):
            while True:
                try:
                    if not configure(provider, confirm, network_target):
                        print(later)
                    break
                except (OSError, ValueError, http.client.HTTPException, getpass.GetPassWarning):
                    print(tr("Save not confirmed. Check this computer is paired, the link is fresh and the credential matches the service.",
                             "未确认保存。请检查电脑是否已配对、链接是否有效、凭据是否属于该服务。"))
                    if not confirm(tr("Retry with a fresh link?", "使用新链接重试？")):
                        break
    except (EOFError, KeyboardInterrupt):
        print(later)
