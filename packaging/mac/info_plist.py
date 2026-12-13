#!/usr/bin/env python3
"""Finishes the Info.plist of the RBI Crate.app that jpackage made.

Declares the .rbicrate type, which RBI Crate owns (UTExportedTypeDeclarations, identifier xyz.etworks.rbicrate,
media type application/x-rbicrate, a kind of ZIP archive), and makes RBI Crate its default viewer. Also sets the
version people see: jpackage needs a first number above zero, so test builds use a stand-in there.

Usage: info_plist.py "RBI Crate.app" VERSION
"""
import plistlib
import sys
from pathlib import Path

app = Path(sys.argv[1])
version = sys.argv[2]
path = app / "Contents" / "Info.plist"
with path.open("rb") as f:
    info = plistlib.load(f)

icon = "RBI Crate.icns"
info["CFBundleDocumentTypes"] = [{
    "CFBundleTypeName": "RBI crate",
    "CFBundleTypeRole": "Viewer",
    "LSHandlerRank": "Owner",
    "LSItemContentTypes": ["xyz.etworks.rbicrate"],
    "CFBundleTypeExtensions": ["rbicrate"],
    "CFBundleTypeIconFile": icon,
}]
info["UTExportedTypeDeclarations"] = [{
    "UTTypeIdentifier": "xyz.etworks.rbicrate",
    "UTTypeDescription": "RBI crate",
    "UTTypeConformsTo": ["public.zip-archive", "public.data", "public.archive"],
    "UTTypeIconFile": icon,
    "UTTypeReferenceURL": "https://rbicrate.etworks.xyz/",
    "UTTypeTagSpecification": {
        "public.filename-extension": ["rbicrate"],
        "public.mime-type": ["application/x-rbicrate", "application/vnd.rbi.crate"],
    },
}]
info.pop("UTImportedTypeDeclarations", None)

info["CFBundleShortVersionString"] = version
info["CFBundleVersion"] = version
info["CFBundleDisplayName"] = "RBI Crate"
info["LSApplicationCategoryType"] = "public.app-category.utilities"
info["NSHumanReadableCopyright"] = "RBI Crate by Maddie/Matta (E_DX), MIT licence. github.com/Edx-X11/rbicrate"
info["NSHighResolutionCapable"] = True
info["NSSupportsAutomaticGraphicsSwitching"] = True
info["LSMinimumSystemVersion"] = "11.0"  # Big Sur: the oldest macOS Java 21 supports on both kinds of Mac

with path.open("wb") as f:
    plistlib.dump(info, f)
print(f"{path}: .rbicrate declared as xyz.etworks.rbicrate, version {version}")
