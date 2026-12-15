#!/usr/bin/env python3
"""Compile every Kotlin Regex(...) literal in the app with ICU, the regex engine Android uses.

Desktop Java accepts some patterns that Android rejects at runtime (an unescaped '}' for
example), and JVM unit tests cannot catch that. This runs the patterns through the system
libicu via ctypes, so it needs no extra packages: on Ubuntu runners libicu is preinstalled.
"""
import ctypes
import ctypes.util
import glob
import pathlib
import re
import sys

ICU_FLAGS = {"IGNORE_CASE": 2, "MULTILINE": 8, "DOT_MATCHES_ALL": 32, "COMMENTS": 4, "LITERAL": 16}


def load_icu():
    candidates = sorted(glob.glob("/usr/lib/*/libicui18n.so.*") + glob.glob("/usr/lib/libicui18n.so.*"))
    named = ctypes.util.find_library("icui18n")
    if named:
        candidates.insert(0, named)
    for path in candidates:
        match = re.search(r"libicui18n\.so\.(\d+)", path)
        if not match:
            continue
        lib = ctypes.CDLL(path)
        suffix = "_" + match.group(1)
        return getattr(lib, "uregex_open" + suffix), getattr(lib, "uregex_close" + suffix), suffix
    sys.exit("check-regex-icu: libicui18n not found")


def kotlin_string(source, start):
    """Decode one Kotlin string literal starting at the opening quote. Returns (value, end)."""
    if source.startswith('"""', start):
        end = source.index('"""', start + 3)
        return source[start + 3:end], end + 3
    out, i = [], start + 1
    escapes = {"n": "\n", "t": "\t", "r": "\r", "b": "\b", "\\": "\\", '"': '"', "'": "'", "$": "$"}
    while source[i] != '"':
        if source[i] == "\\":
            nxt = source[i + 1]
            if nxt == "u":
                out.append(chr(int(source[i + 2:i + 6], 16)))
                i += 6
                continue
            out.append(escapes[nxt])
            i += 2
            continue
        if source[i] == "$" and (source[i + 1] == "{" or source[i + 1].isalpha()):
            raise ValueError("string template inside a Regex literal")
        out.append(source[i])
        i += 1
    return "".join(out), i + 1


def regex_literals(path):
    source = path.read_text(encoding="utf-8")
    for call in re.finditer(r"\bRegex\(\s*", source):
        pos = call.end()
        if source[pos] != '"':
            continue
        line = source.count("\n", 0, call.start()) + 1
        pattern, pos = kotlin_string(source, pos)
        while True:
            plus = re.match(r"\s*\+\s*", source[pos:])
            if not plus or source[pos + plus.end()] != '"':
                break
            more, pos = kotlin_string(source, pos + plus.end())
            pattern += more
        options = re.match(r"\s*,\s*((?:setOf\()?[\w.,\s]*\)?)", source[pos:])
        flags = 0
        if options:
            for name, value in ICU_FLAGS.items():
                if "RegexOption." + name in options.group(1):
                    flags |= value
        yield line, pattern, flags


def main(root):
    uregex_open, uregex_close, suffix = load_icu()
    uregex_open.restype = ctypes.c_void_p
    uregex_open.argtypes = [ctypes.c_void_p, ctypes.c_int32, ctypes.c_uint32, ctypes.c_void_p,
                            ctypes.POINTER(ctypes.c_int)]
    uregex_close.argtypes = [ctypes.c_void_p]
    failures, checked = 0, 0
    for path in sorted(pathlib.Path(root).rglob("*.kt")):
        for line, pattern, flags in regex_literals(path):
            checked += 1
            utf16 = pattern.encode("utf-16-le")
            buffer = ctypes.create_string_buffer(utf16)
            parse_error = ctypes.create_string_buffer(256)
            status = ctypes.c_int(0)
            handle = uregex_open(buffer, len(utf16) // 2, flags, parse_error, ctypes.byref(status))
            if status.value > 0:
                failures += 1
                print(f"::error file={path},line={line}::Android (ICU) rejects this regex, error {status.value}: {pattern}")
            if handle:
                uregex_close(handle)
    print(f"check-regex-icu: {checked} patterns compiled with ICU{suffix}, {failures} rejected")
    return 1 if failures or checked == 0 else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "app/src/main/java"))
