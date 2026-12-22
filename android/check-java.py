"""check-java.py LOOKUPS DEXDUMP: every method that the native game looks up must be a public static method of JNI."""

import re
import sys
from pathlib import Path

dump = Path(sys.argv[2]).read_text()
jni = dump.split("Class descriptor  : 'Lcom/playstation/runsackboyrun/JNI;'")[1].split("Class descriptor")[0]
have = {
	(name, sig)
	for name, sig, access in re.findall(r"name\s+: '(.*?)'\n\s+type\s+: '(.*?)'\n\s+access\s+: 0x\w+ \((.*?)\)", jni)
	if {"PUBLIC", "STATIC"} <= set(access.split())
}
want = {tuple(line.split()[1:]) for line in Path(sys.argv[1]).read_text().splitlines() if line.startswith("static ")}
if want - have or len(want) != 73:
	sys.exit(f"{len(want)} lookups, JNI lacks {sorted(want - have)}")
print(f"java ok: {len(want)} methods")
