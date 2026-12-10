"""Report ELF LOAD-segment alignment of every arm64 .so inside an APK/AAR (16 KB page-size check).

usage: python tools/check_so_align.py <file.apk|file.aar> [...]
A lib is 16 KB compatible when every PT_LOAD p_align >= 16384. For APKs, the zip entry of each
uncompressed .so must also start at a 16 KB offset (checked here too).
"""
import struct
import sys
import zipfile


def load_aligns(data: bytes):
    if data[:4] != b"\x7fELF" or data[4] != 2:
        return None
    endian = "<" if data[5] == 1 else ">"
    e_phoff = struct.unpack_from(endian + "Q", data, 0x20)[0]
    e_phentsize, e_phnum = struct.unpack_from(endian + "HH", data, 0x36)
    out = []
    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        p_type = struct.unpack_from(endian + "I", data, off)[0]
        if p_type == 1:  # PT_LOAD
            out.append(struct.unpack_from(endian + "Q", data, off + 0x30)[0])
    return out


def main(paths):
    bad = 0
    for path in paths:
        print(f"== {path}")
        with zipfile.ZipFile(path) as z:
            for info in z.infolist():
                n = info.filename
                if not n.endswith(".so") or "arm64-v8a" not in n:
                    continue
                aligns = load_aligns(z.read(n))
                ok = aligns is not None and min(aligns) >= 16384
                zip_note = ""
                if path.endswith(".apk"):
                    if info.compress_type == zipfile.ZIP_STORED:
                        # local header = 30 bytes + name + extra
                        with open(path, "rb") as f:
                            f.seek(info.header_offset)
                            hdr = f.read(30)
                            nlen, xlen = struct.unpack_from("<HH", hdr, 26)
                        data_off = info.header_offset + 30 + nlen + xlen
                        zok = data_off % 16384 == 0
                        zip_note = f" zip_offset%16K={'ok' if zok else 'BAD'}"
                        ok = ok and zok
                    else:
                        zip_note = " (compressed)"
                bad += 0 if ok else 1
                print(f"  {'OK ' if ok else 'BAD'} {n} p_align={sorted(set(aligns or []))}{zip_note}")
    print("RESULT:", "all 16 KB aligned" if bad == 0 else f"{bad} lib(s) NOT 16 KB aligned")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
