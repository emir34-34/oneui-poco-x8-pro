#!/bin/bash
# kleeupd derleme: telefon icin arm64 (sistemdeki libcrypto.so'ya bagli). "host" verilirse PC test surumu.
set -euo pipefail
cd "$(dirname "$0")"; P=$(realpath ../../..)
{ echo "// pubkey.pem'den uretilir"; printf 'static const unsigned char KLEE_PUBKEY[32] = {'; openssl pkey -pubin -in pubkey.pem -outform DER | tail -c 32 | xxd -i; echo '};'; } > pubkey.h
mkdir -p build
if [ "${1:-}" = host ]; then gcc -DHOSTTEST -O1 -g -Wall -Wextra -Wno-format-truncation -fsanitize=address,undefined -o build/kleeupd.host kleeupd.c -lcrypto; exit; fi
NDK=~/Android/Sdk/ndk/27.3.13750724/toolchains/llvm/prebuilt/linux-x86_64/bin
"$NDK/aarch64-linux-android33-clang" -O2 -Wall -Wextra -fstack-protector-strong -D_FORTIFY_SOURCE=2 -Wl,-z,max-page-size=16384 -Wl,--allow-shlib-undefined -o build/kleeupd kleeupd.c "$P/work/${BASE:-o9-66}/root/system/lib64/libcrypto.so" -llog
"$NDK/llvm-strip" build/kleeupd; file build/kleeupd; "$NDK/llvm-readelf" -d build/kleeupd | grep NEEDED
