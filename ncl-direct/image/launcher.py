# SPDX-License-Identifier: GPL-2.0-or-later
import os
from pathlib import Path
from queue import Empty, Queue
import subprocess
import threading
import tkinter as tk
from install_game import install
from login import login

events = Queue()
base = Path(__file__).resolve().parent
window = tk.Tk()
window.title("NCL")
window.geometry("800x480")
window.configure(bg="#101d25")
panel = tk.Frame(window, bg="#101d25")
panel.pack(expand=True)
tk.Label(panel, text="NCL   /   Java Edition 1.16.5", fg="#abefc9", bg="#101d25",
         font=("DejaVu Sans", 20, "bold")).pack(pady=16)
status = tk.Label(panel, text="Game files download from Mojang on first use.\nWi-Fi recommended.",
                  fg="white", bg="#101d25", wraplength=610, font=("DejaVu Sans", 13))
status.pack(pady=15)


def run(licensed):
    try:
        account = login(events.put) if licensed else {"NCL_MODE": "demo"}
        install(Path(os.environ["MC_HOME"]), events.put)
        events.put("Starting Minecraft...")
        cmd = str(base / "launch.sh")
        subprocess.run([cmd, "--check"], check=True)
        events.put(account)
    except (OSError, RuntimeError) as error:
        events.put(("error", str(error)[:240]))
    except Exception:
        events.put(("error", "Cannot start. Check network, disk and Java runtime."))


def begin(licensed):
    for button in buttons:
        button.configure(state="disabled")
    status.configure(text="Connecting...")
    threading.Thread(target=run, args=(licensed,), daemon=True).start()


def update():
    try:
        while True:
            item = events.get_nowait()
            if isinstance(item, dict):
                env = dict(os.environ, **item)
                env["NCL_GAME"] = str(Path(env["NCL_GAME"]) / item.get("NCL_ID", "demo"))
                cmd = str(base / "launch.sh")
                window.destroy()
                os.execve(cmd, [cmd], env)
            elif isinstance(item, tuple):
                status.configure(text=item[1])
                for button in buttons:
                    button.configure(state="normal")
            else:
                status.configure(text=item)
    except Empty:
        window.after(100, update)


buttons = []
for title, licensed in [("Microsoft sign-in", True), ("Play demo", False)]:
    button = tk.Button(panel, text=title, width=24, font=("DejaVu Sans", 14),
                       command=lambda mode=licensed: begin(mode))
    button.pack(pady=6)
    buttons.append(button)
window.after(100, update)
window.mainloop()
