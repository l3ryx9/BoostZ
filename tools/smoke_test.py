"""Essai automatique de BoostZ sur un émulateur ou un téléphone branché en adb.

Usage : smoke_test.py normal.apk premium_test.apk dossier_captures
Parcourt les écrans, prend des captures, change de format d'écran, puis touche au hasard.
Échoue si l'application plante ou se bloque.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "app.boostz"
OUT = "captures"
SLOW = float(os.environ.get("SMOKE_DELAY", "1"))
notes = []


def adb(*args, binary=False):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=300)
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")


def sh(cmd):
    return adb("shell", cmd)


def wait(s):
    time.sleep(s * SLOW)


def shot(name):
    with open(os.path.join(OUT, name + ".png"), "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


def nodes():
    """Éléments visibles : (texte, centre x, centre y)."""
    for _ in range(3):
        sh("uiautomator dump /sdcard/ui.xml")
        text = sh("cat /sdcard/ui.xml")
        start = text.find("<?xml")
        try:
            root = ET.fromstring(text[start:].strip().encode()) if start >= 0 else None
        except ET.ParseError:
            root = None
        if root is not None:
            found = []
            for n in root.iter("node"):
                b = re.findall(r"-?\d+", n.get("bounds", ""))
                label = n.get("text") or n.get("content-desc") or ""
                if len(b) == 4 and label:
                    x1, y1, x2, y2 = map(int, b)
                    found.append((label, (x1 + x2) // 2, (y1 + y2) // 2))
            return found
        wait(2)
    return []


def screen_size():
    sizes = re.findall(r"(\d+)x(\d+)", sh("wm size"))
    return tuple(map(int, sizes[-1])) if sizes else (1080, 1920)


def tap(label, scroll=0):
    w, h = screen_size()
    for i in range(scroll + 1):
        for text, x, y in nodes():
            clean = text.replace("\n", " ")
            if clean == label or clean.startswith(label + ","):
                sh(f"input tap {x} {y}")
                wait(2)
                return True
        if i < scroll:
            # Glisse le long du bord droit : ne touche pas les molettes.
            sh(f"input swipe {w - 12} {int(h * .7)} {w - 12} {int(h * .35)} 400")
            wait(1)
    notes.append(f"élément introuvable : {label}")
    return False


def crashes():
    log = adb("logcat", "-d", "-v", "brief")
    found = []
    lines = log.splitlines()
    for i, line in enumerate(lines):
        if "FATAL EXCEPTION" in line and any(PKG in l for l in lines[i:i + 4]):
            found.append("\n".join(lines[i:i + 14]))
        elif f"ANR in {PKG}" in line:
            found.append(line)
    return found


def launch(apk):
    adb("uninstall", PKG)
    result = adb("install", "-g", apk)
    if "Success" not in result:
        notes.append("installation refusée : " + result.strip()[-300:])
        return False
    sh(f"am start -W -n {PKG}/.MainActivity")
    wait(8)
    return True


def main(normal, preview):
    global OUT
    os.makedirs(OUT, exist_ok=True)
    adb("logcat", "-c")
    sh("settings put global window_animation_scale 1")
    problems = []

    # 1. Version normale : publicités, achats, consentement.
    if not launch(normal):
        problems.append("installation impossible")
    else:
        shot("1_accueil")
        tap("Equalizer")
        shot("2_egaliseur")
        tap("Rock", scroll=4)       # allume le moteur
        tap("Studio")
        shot("3_studio")
        tap("Compatibility", scroll=8)
        wait(3)
        shot("4_compatibilite")
        sh("input keyevent 4")
        wait(3)

    # 2. Version de test : tous les modules Premium.
    report = ""
    if not problems and launch(preview):
        tap("Equalizer")
        tap("Rock", scroll=4)
        tap("Studio")
        for title, name in (("BoostZ AI Sound", "5_ia"), ("Hearing protection", "6_audition"),
                            ("Spectrum Analyzer", "7_spectre"), ("Bass Engine Pro", "8_basses"),
                            ("Headphone Optimizer", "9_casques"), ("Compatibility", "10_diagnostic")):
            if tap(title, scroll=8):
                wait(2)
                shot(name)
                sh("input keyevent 4")
                wait(2)
        report = "\n".join(l.split("): ", 1)[-1] for l in adb("logcat", "-d", "-v", "brief", "-s", "BoostZ-Compat").splitlines()
                           if "BoostZ-Compat" in l)

        # 3. Formats d'écran : paysage, puis très petit écran avec texte agrandi.
        tap("Main")
        sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
        wait(4)
        shot("11_paysage")
        sh("settings put system user_rotation 0")
        sh("wm size 720x1280; wm density 360; settings put system font_scale 1.3")
        wait(5)
        shot("12_petit_ecran")
        tap("Equalizer")
        shot("13_petit_egaliseur")
        sh("wm size reset; wm density reset; settings put system font_scale 1.0")
        wait(3)

        # 4. Appuis au hasard.
        sh(f"monkey -p {PKG} --pct-syskeys 0 --throttle 150 -s 42 400")
        wait(3)

    found = crashes()
    problems += found
    lines = ["### " + ("Échec" if problems else "Réussi") + f" : Android {sh('getprop ro.build.version.release').strip()}"]
    lines += ["```", *problems, "```"] if problems else []
    lines += ["Remarques : " + " ; ".join(notes)] if notes else []
    lines += ["<details><summary>Diagnostic</summary>", "", "```", report[-2500:], "```", "</details>"] if report else []
    text = "\n".join(lines)
    print(text)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write(text + "\n")
    return 1 if problems else 0


if __name__ == "__main__":
    if len(sys.argv) > 3:
        OUT = sys.argv[3]
    sys.exit(main(sys.argv[1], sys.argv[2]))
