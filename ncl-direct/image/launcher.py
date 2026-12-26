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
    if licensed in ("angle", "mesh", "gl"):
        try:
            cmd = [str(base / "ncl-probe")]
            if licensed in ("mesh", "gl"):
                cmd.append("--" + licensed)
            result = subprocess.run(cmd, timeout=25, capture_output=True, text=True)
            message = (result.stdout if result.returncode == 0 else result.stderr).strip()
            events.put(("probe", message[:200] or "Bridge test failed"))
        except (OSError, subprocess.TimeoutExpired) as error:
            events.put(("error", str(error)[:200]))
        return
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
    status.configure(text="Linux → Metal: sending 120 frames..." if isinstance(licensed, str) else "Connecting...")
    threading.Thread(target=run, args=(licensed,), daemon=True).start()


def update():
    try:
        while True:
            item = events.get_nowait()
            if isinstance(item, dict):
                env = dict(os.environ, **item)
                env["NCL_GAME"] = str(Path(env["NCL_GAME"]) / item.get("NCL_ID", "demo"))
                env["NCL_METAL"] = str(use_metal.get())
                env["NCL_STATS"] = str(stats.get())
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


use_metal = tk.IntVar(value=0)
modes = tk.Frame(panel, bg="#101d25")
modes.pack()
for number, label in enumerate(("OpenGL", "Metal display", "Metal direct", "Metal only (test)")):
    tk.Radiobutton(modes, text=label, variable=use_metal, value=number,
                   fg="white", bg="#101d25", selectcolor="#183947",
                   font=("DejaVu Sans", 12)).pack(side="left")
stats = tk.IntVar(value=1)
tk.Checkbutton(modes, text="Stats", variable=stats, fg="white", bg="#101d25",
               selectcolor="#183947", font=("DejaVu Sans", 12)).pack(side="left")
buttons = []
for title, licensed in [("Microsoft sign-in", True), ("Play demo", False), ("Metal bridge test", "angle"),
                        ("Texture + depth test", "mesh"), ("OpenGL → Metal", "gl")]:
    button = tk.Button(panel, text=title, width=24, font=("DejaVu Sans", 14),
                       command=lambda mode=licensed: begin(mode))
    button.pack(pady=3)
    buttons.append(button)
window.after(100, update)
window.mainloop()
