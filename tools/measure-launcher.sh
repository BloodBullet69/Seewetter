#!/usr/bin/env bash
# Samples launcher frames and CPU for one phone state.
# usage: measure-launcher.sh <adb> <serial> <label> [seconds]
set -euo pipefail
adb="$1"; serial="$2"; label="$3"; seconds="${4:-10}"
MSYS_NO_PATHCONV=1 "$adb" -s "$serial" shell "
p=com.sec.android.app.launcher
pid=\$(pidof \$p)
cpu() { cut -d')' -f2 /proc/\$pid/stat | awk '{print \$12+\$13}'; }
frames() { dumpsys gfxinfo \$p | grep -m1 'Total frames rendered' | tr -dc 0-9; }
f0=\$(frames); c0=\$(cpu); sleep $seconds; c1=\$(cpu); f1=\$(frames)
echo \"$label seconds=$seconds frames=\$((f1-f0)) cpu_ticks=\$((c1-c0))\"
"
