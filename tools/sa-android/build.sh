#!/usr/bin/env bash
# Intento de compilar el port de GTA San Andreas (PC) para Android arm64.
#
# Parte del port de Linux del proyecto gtasa-pc-matching (SDL2 + OpenGL ES 2 + Vulkan + OpenAL) y lo cross-compila con
# el NDK. Esta ronda: OpenGL ES 2 y Vulkan (se elige al arrancar), Ogg/Vorbis, sin OpenAL, sin vídeos y sin pistas de
# usuario. Cuando todo compile se van añadiendo OpenAL y FFmpeg.
#
# Uso (desde la raíz de este repo):  bash tools/sa-android/build.sh
# Salida: ./sa-out/ (logs, errors.txt y, si todo compila, gta_sa + librerías .so)
#
# El código del juego NO está en este repo: se clona al compilar. Los archivos del juego tampoco: los pone el usuario.

set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_URL="${SA_REPO_URL:-https://github.com/Yexclsv25/gtasa-pc-matching}"
SDL_VERSION="${SDL_VERSION:-2.30.9}"
OGG_VERSION="${OGG_VERSION:-1.3.5}"
VORBIS_VERSION="${VORBIS_VERSION:-1.3.7}"
API="${ANDROID_API:-26}"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
WORK="${SA_WORK:-$PWD/_sa}"
OUT="${SA_OUT:-$PWD/sa-out}"
PREFIX="$WORK/prefix"

mkdir -p "$WORK" "$OUT" "$PREFIX/lib/pkgconfig"

die() { echo "ERROR: $*" >&2; exit 1; }

[ -n "$NDK" ] && [ -d "$NDK" ] || die "No encuentro el NDK (ANDROID_NDK_HOME)"
TOOLCHAIN="$NDK/build/cmake/android.toolchain.cmake"
[ -f "$TOOLCHAIN" ] || die "No existe $TOOLCHAIN"
[ -f "$HERE/shim/android_compat.h" ] || die "Falta $HERE/shim/android_compat.h"
echo "NDK: $NDK"

# Opciones comunes para compilar las dependencias para Android
ANDROID_CMAKE=(-G Ninja -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN" -DANDROID_ABI=arm64-v8a
  -DANDROID_PLATFORM="android-$API" -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX="$PREFIX"
  -DCMAKE_PREFIX_PATH="$PREFIX" -DCMAKE_FIND_ROOT_PATH="$PREFIX" -DCMAKE_POLICY_VERSION_MINIMUM=3.5)

# ---- 1. código del port ------------------------------------------------------------------------
echo "::group::1. Código del port"
if [ ! -d "$WORK/game/.git" ]; then
  git clone --depth 1 "$REPO_URL" "$WORK/game" || die "No se pudo clonar $REPO_URL"
fi
git -C "$WORK/game" log -1 --format='commit %H (%cd)'
echo "::endgroup::"

# ---- 2. cabeceras de RenderWare (vienen en el zip de herramientas del proyecto) ----------------
echo "::group::2. Herramientas (RenderWare SDK)"
RW="$WORK/game/deps/rw36/RW36/Graphics/rwsdk/include/d3d9"
if [ ! -f "$RW/rwcore.h" ]; then
  HASH="$(cut -c1-64 "$WORK/game/tools/deps-zip.sha256")"
  curl -fL --retry 3 -o "$WORK/buildtools.zip" "https://gtasa.alma.mu/gtasa-buildtools.zip?v=$HASH" \
    || die "No se pudo descargar gtasa-buildtools.zip"
  echo "$HASH  $WORK/buildtools.zip" | sha256sum -c - || die "El sha256 del zip no coincide"
  unzip -q -o "$WORK/buildtools.zip" -d "$WORK/game" || die "No se pudo descomprimir el zip"
  rm -f "$WORK/buildtools.zip"
fi
[ -f "$RW/rwcore.h" ] || die "Falta $RW/rwcore.h"
echo "OK: $RW"
echo "::endgroup::"

# ---- 3. SDL2 para Android ----------------------------------------------------------------------
echo "::group::3. SDL2 $SDL_VERSION para Android arm64"
if [ ! -f "$PREFIX/lib/libSDL2.so" ]; then
  curl -fL --retry 3 -o "$WORK/sdl.tgz" \
    "https://github.com/libsdl-org/SDL/releases/download/release-${SDL_VERSION}/SDL2-${SDL_VERSION}.tar.gz" \
    || die "No se pudo descargar SDL2"
  tar -xzf "$WORK/sdl.tgz" -C "$WORK" || die "No se pudo descomprimir SDL2"
  cmake -S "$WORK/SDL2-$SDL_VERSION" -B "$WORK/sdl-build" "${ANDROID_CMAKE[@]}" \
    -DSDL_SHARED=ON -DSDL_STATIC=OFF -DSDL_TEST=OFF -DSDL_INSTALL_TESTS=OFF || die "Falló configurar SDL2"
  cmake --build "$WORK/sdl-build" || die "Falló compilar SDL2"
  cmake --install "$WORK/sdl-build" || die "Falló instalar SDL2"
fi
ls "$PREFIX/lib" "$PREFIX/lib/pkgconfig" || true
if [ ! -f "$PREFIX/lib/pkgconfig/sdl2.pc" ]; then
  echo "SDL2 no dejó sdl2.pc: lo escribo a mano"
  cat > "$PREFIX/lib/pkgconfig/sdl2.pc" <<EOF
prefix=$PREFIX
libdir=\${prefix}/lib
includedir=\${prefix}/include
Name: sdl2
Description: Simple DirectMedia Layer
Version: $SDL_VERSION
Libs: -L\${libdir} -lSDL2
Cflags: -I\${includedir} -I\${includedir}/SDL2
EOF
fi
# OpenGL ES 2 y EGL vienen en el sysroot del NDK, pero sin .pc: se lo fabrico a pkg-config
cat > "$PREFIX/lib/pkgconfig/glesv2.pc" <<EOF
Name: glesv2
Description: OpenGL ES 2.0 (NDK)
Version: 2.0
Libs: -lGLESv2 -lEGL
Cflags:
EOF
echo "::endgroup::"

# ---- 3b. Ogg y Vorbis (el juego usa vorbisfile para su audio) ----------------------------------
echo "::group::3b. libogg $OGG_VERSION y libvorbis $VORBIS_VERSION"
if [ ! -f "$PREFIX/lib/pkgconfig/vorbisfile.pc" ]; then
  curl -fL --retry 3 -o "$WORK/ogg.tgz" \
    "https://github.com/xiph/ogg/releases/download/v${OGG_VERSION}/libogg-${OGG_VERSION}.tar.gz" \
    || curl -fL --retry 3 -o "$WORK/ogg.tgz" "https://downloads.xiph.org/releases/ogg/libogg-${OGG_VERSION}.tar.gz" \
    || die "No se pudo descargar libogg"
  curl -fL --retry 3 -o "$WORK/vorbis.tgz" \
    "https://github.com/xiph/vorbis/releases/download/v${VORBIS_VERSION}/libvorbis-${VORBIS_VERSION}.tar.gz" \
    || curl -fL --retry 3 -o "$WORK/vorbis.tgz" "https://downloads.xiph.org/releases/vorbis/libvorbis-${VORBIS_VERSION}.tar.gz" \
    || die "No se pudo descargar libvorbis"
  tar -xzf "$WORK/ogg.tgz" -C "$WORK" || die "No se pudo descomprimir libogg"
  tar -xzf "$WORK/vorbis.tgz" -C "$WORK" || die "No se pudo descomprimir libvorbis"
  cmake -S "$WORK/libogg-$OGG_VERSION" -B "$WORK/ogg-build" "${ANDROID_CMAKE[@]}" \
    -DBUILD_SHARED_LIBS=ON -DINSTALL_DOCS=OFF || die "Falló configurar libogg"
  cmake --build "$WORK/ogg-build" || die "Falló compilar libogg"
  cmake --install "$WORK/ogg-build" || die "Falló instalar libogg"
  cmake -S "$WORK/libvorbis-$VORBIS_VERSION" -B "$WORK/vorbis-build" "${ANDROID_CMAKE[@]}" \
    -DBUILD_SHARED_LIBS=ON || die "Falló configurar libvorbis"
  cmake --build "$WORK/vorbis-build" || die "Falló compilar libvorbis"
  cmake --install "$WORK/vorbis-build" || die "Falló instalar libvorbis"
fi
ls "$PREFIX/lib" "$PREFIX/lib/pkgconfig" || true
[ -f "$PREFIX/lib/pkgconfig/vorbisfile.pc" ] || die "libvorbis no dejó vorbisfile.pc"
echo "::endgroup::"

# ---- 3c. Vulkan: cabeceras y libvulkan vienen en el sysroot del NDK; shaderc, en sources/third_party ---------
echo "::group::3c. Vulkan (NDK)"
VULKAN_MODE=off
SHADERC_DIR="$NDK/sources/third_party/shaderc"
SHADERC_LIB_DIR="$SHADERC_DIR/libs/c++_static/arm64-v8a"
if [ -f "$SHADERC_LIB_DIR/libshaderc.a" ] && [ -f "$SHADERC_DIR/include/shaderc/shaderc.h" ]; then
  cat > "$PREFIX/lib/pkgconfig/vulkan.pc" <<EOF
Name: vulkan
Description: Vulkan (NDK)
Version: 1.1.0
Libs: -lvulkan
Cflags:
EOF
  cat > "$PREFIX/lib/pkgconfig/shaderc.pc" <<EOF
Name: shaderc
Description: shaderc (NDK)
Version: 2023.0
Libs: -L$SHADERC_LIB_DIR -lshaderc
Cflags: -I$SHADERC_DIR/include
EOF
  VULKAN_MODE=on
  echo "Vulkan: ON (shaderc del NDK en $SHADERC_LIB_DIR)"
else
  echo "AVISO: este NDK no trae shaderc ($SHADERC_LIB_DIR); se compila solo con OpenGL ES"
fi
echo "::endgroup::"

# ---- 3d. parches para Android (bionic no es glibc) ---------------------------------------------
echo "::group::3d. Parches para Android"
W="$WORK/game/port/linux/platform/win32.cpp"
# fopencookie es de glibc; bionic tiene funopen, que es lo que ya usa la rama de macOS
sed -i 's/^#if defined(__APPLE__)$/#if defined(__APPLE__) || defined(__ANDROID__)/' "$W"
# bionic no tiene pthread_cancel; TerminateThread no lo llama nadie (lo dice el propio código)
sed -i 's/return pthread_cancel(thread->thread) == 0;/return FALSE;  \/\/ bionic: sin pthread_cancel/' "$W"
grep -n '__ANDROID__\|bionic' "$W" || echo "AVISO: no se aplicó ningún parche a win32.cpp (¿cambió el código?)"
echo "::endgroup::"

# ---- 4. configurar y compilar el juego ---------------------------------------------------------
export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_PATH="$PREFIX/lib/pkgconfig"
BUILD="$WORK/game/build/android"
SHIM="-include $HERE/shim/android_compat.h"

echo "::group::4a. Configurar (cmake)"
cmake -S "$WORK/game/port/linux" -B "$BUILD" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM="android-$API" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_C_FLAGS="$SHIM" -DCMAKE_CXX_FLAGS="$SHIM" \
  -DCMAKE_EXE_LINKER_FLAGS="-L$PREFIX/lib -Wl,-rpath-link,$PREFIX/lib" \
  -DGTASA_PORT_ARCH=aarch64 \
  -DGTASA_PORT_WINDOW=sdl2 -DGTASA_PORT_RENDERER=gles2 \
  -DGTASA_PORT_VULKAN="$VULKAN_MODE" -DGTASA_PORT_AUDIO=null -DGTASA_PORT_MOVIES=null -DGTASA_PORT_USERTRACKS=null \
  2>&1 | tee "$OUT/configure.log"
CFG=${PIPESTATUS[0]}
echo "::endgroup::"
if [ "$CFG" -ne 0 ]; then
  echo "---- Últimas líneas de configure ----"
  tail -n 60 "$OUT/configure.log"
  die "Falló la configuración de cmake"
fi
grep -i 'vorbis\|Linux port' "$OUT/configure.log" || true

echo "::group::4b. Compilar (ninja -k 0: sigue aunque fallen unidades)"
cmake --build "$BUILD" -- -k 0 2>&1 | tee "$OUT/build.log"
STATUS=${PIPESTATUS[0]}
echo "::endgroup::"

# ---- 5. resumen ---------------------------------------------------------------------------------
FAILED=$(grep -c '^FAILED:' "$OUT/build.log" || true)
grep -E 'error:|undefined reference|fatal error|undefined symbol' "$OUT/build.log" \
  | sed -E 's#/[^ :]*/(src|port)/#\1/#' | sort | uniq -c | sort -rn | head -n 80 > "$OUT/errors.txt"

echo
echo "================ RESUMEN ================"
echo "Renderers: OpenGL ES 2 + Vulkan=$VULKAN_MODE"
echo "Unidades que fallaron: $FAILED"
echo "Errores más repetidos (veces / mensaje):"
cat "$OUT/errors.txt"
echo "========================================="

if [ "$STATUS" -eq 0 ] && [ -f "$BUILD/gta_sa" ]; then
  cp "$BUILD/gta_sa" "$OUT/" && cp "$PREFIX"/lib/*.so "$OUT/" 2>/dev/null
  echo "COMPILÓ: $OUT/gta_sa"
  exit 0
fi
echo "No compiló todavía (código $STATUS)."
exit 1
