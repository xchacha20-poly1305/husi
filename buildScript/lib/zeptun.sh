#!/usr/bin/env bash
set -eo pipefail
source buildScript/init/env_ndk.sh

revision=17799b0c8c49b79c4900ca69cd427a8d110dfaec
mkdir -p androidApp/build
source_dir=$(mktemp -d androidApp/build/zeptun.XXXXXXXX)
trap 'rm -rf "$source_dir"' EXIT
git init -q "$source_dir"
git -C "$source_dir" fetch --depth 1 https://github.com/xingluo233/zeptun.git "$revision"
git -C "$source_dir" checkout -q --detach "$revision"
git -C "$source_dir" apply < buildScript/lib/zeptun-rto.patch
if [[ ${ZEPTUN_TEST:-0} == 1 ]]; then
    (cd "$source_dir" && zig build test -j2 --summary all)
fi
sh "$source_dir/scripts/build_android.sh"
for abi in arm64-v8a armeabi-v7a x86 x86_64; do
    install -Dm644 "$source_dir/zig-out/android/jniLibs/$abi/libzeptun-jni.so" \
        "androidApp/src/main/jniLibs/$abi/libzeptun-jni.so"
done
