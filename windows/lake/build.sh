#!/bin/bash
# Makes build/native/lake.dll from the unchanged Kotlin sources of scene and weather and those of this folder, in about a
# minute. For Git Bash on Windows; needs Java and Kotlin/Native, in KONAN_HOME or in ~/.konan as Gradle puts it there.
# When it first runs, Kotlin/Native fetches its own compiler parts into KONAN_DATA_DIR or ~/.konan.
set -e
cd "$(dirname "$0")"
out=build/native
data=${KONAN_DATA_DIR:-$HOME/.konan}
home=${KONAN_HOME:-$(ls -d "$HOME"/.konan/kotlin-native-prebuilt-windows-x86_64-* 2>/dev/null | sort -V | tail -1)}
[ -x "$home/bin/kotlinc-native" ] || { echo "Kotlin/Native not found; set KONAN_HOME" >&2; exit 1; }
mkdir -p $out
# Nothing old may pass for the result of a step that failed.
rm -f $out/lake.klib $out/lake.dll
export JAVA_OPTS="${JAVA_OPTS:--Xmx3G}"

# First everything as a library and only then the bridge as the DLL: in one step all public functions would be exported.
# PngAtlas packs pictures for the phone and would need java.util.zip.
find ../../scene/src/main/kotlin ../../weather/src/main/kotlin src/main/kotlin src/native/kotlin -name '*.kt' ! -name PngAtlas.kt ! -name Bridge.kt > $out/sources
"$home/bin/kotlinc-native" -p library -nowarn -module-name lake -o $out/lake @$out/sources

clang=$(cygpath -u "$data"/dependencies/llvm-*-x86_64-windows-*/bin/clang.exe | sort -V | tail -1)
"$clang" -target x86_64-pc-windows-gnu -O2 -fno-builtin -c src/native/c/math.c -o $out/math.o

# The collector runs only when the player asks for it. Without its allocator in pages the heap is about two megabytes
# smaller. Variables of a thread are those of Windows itself instead of emulated ones, and the processor may be any since
# about 2009.
"$home/bin/kotlinc-native" -p dynamic -opt -nowarn -module-name lake_bridge -library $out/lake.klib -o $out/lake src/native/kotlin/app/seewetter/desktop/Bridge.kt \
    -linker-options $out/math.o -Xbinary=gc=stwms -Xbinary=gcSchedulerType=manual -Xbinary=pagedAllocator=false -Xbinary=fixedBlockPageSize=16 -Xbinary=preCodegenInlineThreshold=40 \
    "-Xoverride-konan-properties=targetCpu.mingw_x64=x86-64-v2;targetCpuFeatures.mingw_x64=;clangFlags.mingw_x64=-cc1 -emit-obj -disable-llvm-passes -x ir -ffunction-sections -fdata-sections"
ls -l $out/lake.dll
