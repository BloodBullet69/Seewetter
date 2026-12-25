"""Makes licenses.txt anew: the licence texts of everything by others that is in the two programs and in lake.dll.

    python licenses.py            after every change of a Cargo.lock; needs cargo in the PATH and Kotlin/Native in ~/.konan
"""
import glob, os, re, subprocess, tomllib

HERE = os.path.dirname(os.path.abspath(__file__))
TARGET = "x86_64-pc-windows-gnullvm"
APACHE = "Version 2.0, January 2004"
RULE = "=" * 100 + "\n"
# The LICENSE.chromium that the sources of AccessKit name; its crates do not bring the file.
CHROMIUM = """Copyright 2015 The Chromium Authors. All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are
met:

   * Redistributions of source code must retain the above copyright
notice, this list of conditions and the following disclaimer.
   * Redistributions in binary form must reproduce the above
copyright notice, this list of conditions and the following disclaimer
in the documentation and/or other materials provided with the
distribution.
   * Neither the name of Google Inc. nor the names of its
contributors may be used to endorse or promote products derived from
this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
"AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE."""


def read(path):
    text = open(path, "rb").read().decode("utf-8", "replace").replace("\r\n", "\n").strip("\ufeff\n ")
    return "\n".join(line.rstrip() for line in text.split("\n"))


def crates(folder):
    """Name, version and licence of every library whose code ends up in the program."""
    lines = subprocess.run(["cargo", "tree", "--locked", "-e", "normal", "--target", TARGET, "--prefix", "none", "-f", "{p}|{l}"], cwd=folder, capture_output=True, text=True, check=True).stdout.splitlines()
    for line in lines:
        name, licence = line.replace(" (*)", "").split("|")
        name, version = name.split()[:2]
        if not name.startswith("seewetter"): yield name, version[1:], licence.strip()


def texts(folder, licence):
    """The files that belong to a library: where it lets us choose, those of the MIT licence."""
    files = [f for f in glob.glob(folder + "/*") + glob.glob(folder + "/LICENSES/*") if os.path.isfile(f) and re.match(r"(un)?licen[cs]e|copying|notice|copyright", os.path.basename(f), re.I) or "LICENSES" in f and os.path.isfile(f)]
    if " AND " not in licence and "MIT" in licence:
        chosen = [f for f in files if "mit" in os.path.basename(f).lower()]
        plain = [f for f in files if os.path.basename(f).lower().split(".")[0] in ("license", "licence", "copying")]
        files = chosen or plain[:1] or files
    if "Slint" in licence: files = [f for f in files if "Royalty-free" in f]
    return [read(f) for f in files if os.path.splitext(f)[1] != ".html"]


def standard(kind, folder):
    """For libraries that name their licence but do not bring its text."""
    about = tomllib.load(open(folder + "/Cargo.toml", "rb"))["package"]
    who = ", ".join(re.sub(r"\s*<.*?>", "", author) for author in about.get("authors", [])) or f"the authors of {about['name']}"
    return read(HERE + "/../../LICENSE").replace(re.search(r"Copyright.*", read(HERE + "/../../LICENSE"))[0], f"Copyright (c) {who}") if kind == "MIT" else None


def main():
    konan = sorted(glob.glob(os.path.expanduser("~/.konan/kotlin-native-prebuilt-windows-*")))[-1] + "/licenses/"
    registry = glob.glob(os.path.expanduser("~/.cargo/registry/src/*"))
    found, lost = {}, []
    everything = {crate for folder in (HERE, HERE + "/../player") for crate in crates(folder)}
    for name, version, licence in sorted(everything):
        folder = next(p for p in (f"{r}/{name}-{version}" for r in registry) if os.path.isdir(p))
        all_texts = texts(folder, licence)
        if not all_texts and "MIT" in licence: all_texts = [standard("MIT", folder)]
        if not all_texts and "Apache-2.0" in licence: all_texts = ["Apache License"]
        if not all_texts and "BSL-1.0" in licence: all_texts = [read(konan + "third_party/boost_LICENSE.txt")]
        if not all_texts: lost.append(f"{name} {version} ({licence})")
        for text in all_texts:
            # The long text of the Apache licence is always the same and stands at the end once.
            key = "Apache License" if APACHE in text or text == "Apache License" else text
            found.setdefault(key, []).append(f"{name} {version}")
    assert not lost, lost

    mingw = os.path.expanduser("~/.konan/dependencies/msys2-mingw-w64-x86_64-2/share/licenses/")
    out = [read(HERE + "/../../LICENSE"), "", "This is the license of Seewetter itself. The programs also contain work by others, which keeps the licenses below.\n"]

    def part(who, text): out.extend([RULE + who, "", text, ""])

    part("lake.dll: Kotlin and Kotlin/Native, kotlinx.serialization", read(konan + "NOTICE.txt") + "\n\nApache License 2.0, see the end of this file.")
    for file, who in [("harmony_NOTICE", "Apache Harmony"), ("libbacktrace_LICENSE", "libbacktrace"), ("mpmc_queue_LICENSE", "mpmc_queue"), ("mingw-w64-headers_LICENSE", "mingw-w64")]:
        part("In lake.dll through Kotlin/Native: " + who, read(f"{konan}third_party/{file}.txt"))
    part("In lake.dll and in the programs: winpthreads and the runtime of mingw-w64", read(mingw + "libwinpthread/COPYING"))
    part("In lake.dll: the runtime libraries of GCC", "Under the GNU General Public License, version 3, with the GCC Runtime Library Exception, version 3.1, which allows to pass on\nprograms with them under any terms: https://www.gnu.org/licenses/gcc-exception-3.1.html")
    part("In the programs: the standard library of Rust and libunwind of LLVM", "The standard library is under the MIT license or the Apache License 2.0, copyright of The Rust Project contributors.\nlibunwind is under the Apache License 2.0 with LLVM Exceptions, https://llvm.org/LICENSE.txt.")
    part("In seewetter-settings.exe through AccessKit (accesskit, accesskit_consumer, accesskit_windows): parts derived from Chromium", CHROMIUM)
    apache = found.pop("Apache License")
    slint = [text for text in found if "Royalty" in text]
    for text in slint + sorted((t for t in found if t not in slint), key=lambda t: found[t][0].lower()): part(", ".join(found[text]), text)
    part("Under the Apache License 2.0: " + ", ".join(sorted(set(apache))) + ", and those named above", read(konan + "LICENSE.txt"))
    with open(HERE + "/licenses.txt", "w", encoding="utf-8", newline="\n") as file: file.write("\n".join(out).rstrip() + "\n")
    print(f"{len(everything)} libraries, {len(found) + 1} texts")


main()
