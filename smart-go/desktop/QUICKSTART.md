# Local KataGo on Linux x86-64

Use a graphical desktop with Git, OpenSSL, curl, flock and Python 3.13 with venv (or uv). Use a trusted LAN. Allow the board to reach TCP and UDP port 8767 only on that network.

```sh
git clone -b smart-go-v0.9.2 https://github.com/pedante/IZIS-Open.git
cd IZIS-Open/smart-go/desktop
./install.sh
./run.sh
```

Installation pins KaTrain including its standard network and checks the official KataGo CPU download. Repeat safely. Use `./install.sh --autostart` for XDG login startup. Disable Smart Go in your desktop startup apps to undo. Run `./run.sh --pair` in a private terminal to see pairing details, also available at ordinary interactive startup. Keep the key private. Existing users should set `IZIS_RUNTIME` to their saved directory if different from runtime/local-9 or the fallback runtime/session. Use the same directory at login.

Choose Local Computer in New Game or Local KataGo in Review. Select your computer and copy its certificate fingerprint and key once. Smart Go remembers it and verifies its identity after address changes. Only an authenticated request starts the KaTrain window and engine. Keep it open during play. After closing, restart with `./run.sh`. Optional ranked play uses the verified Human SL network. To install it run `.venv/bin/python -c 'from izis_katrain.human_model import install; install("runtime/katago")'` (99 MB), then restart.

If offline, wake the computer, check the desktop terminal and Wi-Fi isolation, start the companion and choose Retry. Search uses UDP. Use manual pairing for blocked broadcasts. If the certificate changed, compare the new fingerprint directly on the desktop before pairing. Never expose these ports on the internet.
