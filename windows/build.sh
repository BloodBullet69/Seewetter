#!/bin/bash
# Makes the whole program: seewetter.exe, seewetter-settings.exe, lake.dll and the licences, side by side in out/. For Git Bash on
# Windows; needs Rust for the target x86_64-pc-windows-gnullvm (cargo in the PATH) and what lake/build.sh needs.
#
#   build.sh [test] [arguments for cargo]     with "test" the tests of all parts have to pass first
set -e
cd "$(dirname "$0")"
if [ "$1" = test ]; then
    shift
    (cd .. && ./gradlew :scene:test :weather:test :desktop:test)
    # One after the other: the settings program brings the tests of what it shares with the player along.
    for part in player settings; do (cd $part && cargo test --release --locked "$@"); done
fi
target=x86_64-pc-windows-gnullvm
# Messages of the libraries used, and of code made while building, would otherwise tell in the program where they lie on this PC.
private="target.$target.rustflags=['--remap-path-prefix=$(cygpath -w "${CARGO_HOME:-$HOME/.cargo}")=cargo','--remap-path-prefix=$(cygpath -w "$PWD")=windows']"
failed=
lake/build.sh &
# Cargo looks for its settings where it is started.
for part in player settings; do (cd $part && cargo build --release --locked --config "$private" "$@") || failed=1; done
# Also after a failure: nothing goes on behind anybody's back.
wait $! || failed=1
[ -z "$failed" ] || { echo "Not everything could be made; out/ is as it was." >&2; exit 1; }
mkdir -p out
cp lake/build/native/lake.dll {player,settings}/target/$target/release/*.exe settings/licenses.txt out/
ls -l out
