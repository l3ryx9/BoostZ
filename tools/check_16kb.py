"""Vérifie que les bibliothèques natives d'un APK acceptent les pages mémoire de 16 Ko
(exigé par Google Play et par les téléphones récents). Usage : check_16kb.py application.apk"""
import struct
import sys
import zipfile

PAGE = 16384


def load_alignment(elf):
    """Plus petit alignement des segments chargés en mémoire d'une bibliothèque 64 bits."""
    if elf[:4] != b"\x7fELF" or elf[4] != 2:
        return PAGE
    offset = struct.unpack_from("<Q", elf, 32)[0]
    size, count = struct.unpack_from("<HH", elf, 54)
    aligns = [struct.unpack_from("<Q", elf, offset + i * size + 48)[0]
              for i in range(count) if struct.unpack_from("<I", elf, offset + i * size)[0] == 1]
    return min(aligns or [PAGE])


def main(apk):
    bad = 0
    with zipfile.ZipFile(apk) as z, open(apk, "rb") as raw:
        libs = [i for i in z.infolist() if i.filename.endswith(".so") and ("arm64" in i.filename or "x86_64" in i.filename)]
        for i in libs:
            align = load_alignment(z.read(i))
            raw.seek(i.header_offset + 26)
            name, extra = struct.unpack("<HH", raw.read(4))
            start = i.header_offset + 30 + name + extra
            ok = align >= PAGE and (i.compress_type != zipfile.ZIP_STORED or start % PAGE == 0)
            bad += not ok
            print(("OK      " if ok else "A REVOIR"), i.filename, "alignement", align)
    print("Aucune bibliothèque native 64 bits." if not libs else f"{len(libs) - bad}/{len(libs)} compatibles 16 Ko")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
