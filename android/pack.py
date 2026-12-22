"""pack.py BASE_APK DIR OUT: BASE_APK plus every file of DIR. The game data stays uncompressed: it is read in place."""

import os
import sys
import zipfile

base, folder, out = sys.argv[1:]
with zipfile.ZipFile(base) as src, zipfile.ZipFile(out, "w") as dst:
	for item in src.infolist():
		dst.writestr(item, src.read(item), item.compress_type)
	for root, _, names in sorted(os.walk(folder)):
		for name in sorted(names):
			path = os.path.join(root, name)
			stored = name.endswith((".obb", ".dex"))
			dst.write(path, os.path.relpath(path, folder), zipfile.ZIP_STORED if stored else zipfile.ZIP_DEFLATED)
