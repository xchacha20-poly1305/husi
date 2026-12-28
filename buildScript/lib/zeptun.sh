#!/usr/bin/env bash
set -eo pipefail
source buildScript/init/env_ndk.sh

revision=ec93fcce9b5554bfc420f04fb22b5ed57cc1a41c
source_dir=androidApp/build/zeptun
git init -q "$source_dir"
if ! git -C "$source_dir" cat-file -e "$revision^{commit}" 2>/dev/null; then
    git -C "$source_dir" fetch --depth 1 https://github.com/Noisemux/zeptun.git "$revision"
fi
git -C "$source_dir" checkout -q --detach "$revision"
sh "$source_dir/scripts/build_android.sh"
for abi in arm64-v8a armeabi-v7a x86 x86_64; do
    install -Dm644 "$source_dir/zig-out/android/jniLibs/$abi/libzeptun-jni.so" \
        "androidApp/src/main/jniLibs/$abi/libzeptun-jni.so"
done
