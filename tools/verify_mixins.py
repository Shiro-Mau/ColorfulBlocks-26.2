"""Gate the built jar against the Mixin rules that silently disabled two earlier builds.

Mixin refuses to apply a mixin that declares any NON-PRIVATE static member, and it refuses quietly
(one log line, game keeps running, feature simply never works). Both earlier failures were of this
kind, so this runs on every build artifact and fails loudly instead.

It also prints the injection targets that were actually compiled in, so "the string is in the class
file" can never again be mistaken for "Mixin can resolve it".

Usage: python verify_mixins.py <path-to-jar>
"""

import glob
import os
import re
import shutil
import subprocess
import sys
import zipfile

def find_javap():
    """Locate javap without hard-coding a machine-specific JDK path.

    Order: $JAVA_HOME, then whatever is on PATH, then any JDK installed in the usual Windows
    location (a wildcard, so a different JDK version does not need a code change).
    """
    candidates = []
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        for name in ("javap.exe", "javap"):
            candidates.append(os.path.join(java_home, "bin", name))
    which = shutil.which("javap")
    if which:
        candidates.append(which)
    for pattern in (r"C:\Program Files\Java\jdk*\bin\javap.exe",
                    r"C:\Program Files\Eclipse Adoptium\jdk*\bin\javap.exe"):
        candidates.extend(sorted(glob.glob(pattern), reverse=True))

    for c in candidates:
        if not os.path.isfile(c):
            continue
        try:
            subprocess.run([c, "-version"], capture_output=True, check=True)
            return c
        except Exception:
            continue
    raise SystemExit("javap not found: set JAVA_HOME or put javap on PATH")


def main():
    if len(sys.argv) < 2:
        raise SystemExit("usage: verify_mixins.py <jar>")
    jar = sys.argv[1]
    javap = find_javap()

    with zipfile.ZipFile(jar) as z:
        names = z.namelist()
        mixin_classes = sorted(n for n in names if n.startswith("pageqwq/colorbmc/mixin/")
                               and n.endswith(".class"))
        configs = sorted(n for n in names if n.endswith(".mixins.json"))

    print("checking %s" % os.path.basename(jar))
    print("  mixin classes: %d, configs: %s" % (len(mixin_classes), ", ".join(configs)))

    # --- which mixins are actually registered in the configs ---
    import json
    registered = []
    with zipfile.ZipFile(jar) as z:
        for cfg in configs:
            body = json.loads(z.read(cfg).decode("utf-8"))
            for side in ("mixins", "client", "server"):
                registered.extend(body.get(side) or [])
    print("  registered: %s" % ", ".join(sorted(registered)))

    problems = []
    import tempfile
    tmp = tempfile.mkdtemp(prefix="mixinverify")

    with zipfile.ZipFile(jar) as z:
        for entry in mixin_classes:
            z.extract(entry, tmp)

    for entry in mixin_classes:
        cls_name = os.path.basename(entry)[:-6]
        if "$" in cls_name:
            continue  # inner helper classes (records etc.) are not mixins themselves
        path = os.path.join(tmp, entry.replace("/", os.sep))
        out = subprocess.run([javap, "-p", path], capture_output=True, text=True,
                             encoding="utf-8", errors="replace").stdout

        # --- rule 1: no non-private static methods ---
        for line in out.splitlines():
            line = line.strip()
            if not line.endswith(";"):
                continue
            head = line.split("(")[0].strip()
            is_static = " static " in (" " + head + " ")
            is_private = head.startswith("private ")
            if "(" in line and is_static and not is_private:
                problems.append("%s: non-private static method -> %s" % (cls_name, line))

        # --- rule 2: no non-private static fields (mutable state in a mixin is rejected too) ---
        for line in out.splitlines():
            line = line.strip()
            if "(" in line or not line.endswith(";"):
                continue
            if line == "static {};":
                continue  # the static initialiser block, not a field
            head = line.rsplit(" ", 1)[0]
            if " static " in (" " + head + " ") and not head.startswith("private "):
                problems.append("%s: non-private static field -> %s" % (cls_name, line))

        # --- what injection targets are compiled in ---
        raw = open(path, "rb").read().decode("latin-1")
        targets = set()
        for pat, label in ((r"net/minecraft/client/resources/MapTextureManager\$MapInstance", "innerTarget"),
                           (r"net/minecraft/client/resources/MapTextureManager(?![$\w])", "target"),
                           (r"[A-Za-z]+;upload\(\)V", "call"),
                           (r"updateTextureIfNeeded|getOrCreateMapInstance|prepareMapTexture", "method")):
            for m in re.finditer(pat, raw):
                targets.add((label, m.group(0)))
        if targets:
            print("  %s -> %s" % (cls_name, ", ".join("%s=%s" % t for t in sorted(targets))))

    if problems:
        print("\nFAILED - Mixin would reject these:")
        for p in problems:
            print("  " + p)
        raise SystemExit(1)

    print("\nOK: no mixin declares a non-private static member")


if __name__ == "__main__":
    main()
