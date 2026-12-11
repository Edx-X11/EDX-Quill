#!/usr/bin/env python3
"""Finishes the Info.plist of the EDX Quill.app that jpackage made.

jpackage's own file associations claim .docx and friends as if EDX Quill invented them. Instead, this lists
EDX Quill as *one* app that can open Word, RTF, text and JSON files (Finder: Open With), without taking over
the file types from Word or Pages, and declares the .rbicrate type, which EDX Quill does own.

Usage: info_plist.py "EDX Quill.app" VERSION
"""
import plistlib
import sys
from pathlib import Path

app = Path(sys.argv[1])
version = sys.argv[2]
path = app / "Contents" / "Info.plist"
with path.open("rb") as f:
    info = plistlib.load(f)


def opens(name, utis, exts, rank="Alternate"):
    return {
        "CFBundleTypeName": name,
        "CFBundleTypeRole": "Editor",
        "LSHandlerRank": rank,
        "LSItemContentTypes": utis,
        "CFBundleTypeExtensions": exts,
        "CFBundleTypeIconFile": "EDX Quill.icns",
    }


info["CFBundleDocumentTypes"] = [
    opens("Word document", ["org.openxmlformats.wordprocessingml.document"], ["docx"]),
    opens("Word 97-2003 document", ["com.microsoft.word.doc"], ["doc"]),
    opens("Rich Text document", ["public.rtf"], ["rtf"]),
    opens("Plain text", ["public.plain-text"], ["txt", "text"]),
    opens("JSON", ["public.json"], ["json"]),
    {**opens("RBI crate", ["io.github.edxx11.rbi.crate"], ["rbicrate"], rank="Default"), "CFBundleTypeRole": "Viewer"},
]
info["UTExportedTypeDeclarations"] = [{
    "UTTypeIdentifier": "io.github.edxx11.rbi.crate",
    "UTTypeDescription": "RBI crate",
    "UTTypeConformsTo": ["public.zip-archive", "public.data"],
    "UTTypeIconFile": "EDX Quill.icns",
    "UTTypeTagSpecification": {
        "public.filename-extension": ["rbicrate"],
        "public.mime-type": ["application/vnd.rbi.crate"],
    },
}]
info.pop("UTImportedTypeDeclarations", None)

# The version people see (jpackage needs a first number above zero, so test builds use a stand-in there)
info["CFBundleShortVersionString"] = version
info["CFBundleVersion"] = version
info["CFBundleDisplayName"] = "EDX Quill"
info["LSApplicationCategoryType"] = "public.app-category.productivity"
info["NSHumanReadableCopyright"] = "EDX Quill, MIT licence. github.com/Edx-X11/EDX-Quill"
info["NSHighResolutionCapable"] = True
info["NSSupportsAutomaticGraphicsSwitching"] = True
info["LSMinimumSystemVersion"] = "11.0"   # Big Sur: the oldest macOS Java 21 supports on both kinds of Mac

with path.open("wb") as f:
    plistlib.dump(info, f)
print(f"{path}: {len(info['CFBundleDocumentTypes'])} document types, version {version}")
