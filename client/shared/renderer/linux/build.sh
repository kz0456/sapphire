#!/bin/bash
# Builds the renderer of both versions with podman: build.sh <output folder>
set -euo pipefail
mkdir -p "$1"
out=$(realpath "$1") here=$(dirname "$(realpath "$0")")
source=$(realpath "$here/../../../..")
podman build -t sapphire-renderer -f "$here/Containerfile" "$here"
for target in 1.8.9:client/1.8.9/astatine/native 1.7.10:client/1.7.10/vulkan/native; do
  version=${target%%:*}
  mkdir -p "$out/$version"
  podman run --rm -v "$source:/src:ro" -v "$out/$version:/out" sapphire-renderer bash -c \
    "cmake -G Ninja -S /src/${target#*:} -B /build -DCMAKE_BUILD_TYPE=Release -DASTATINE_OUTPUT_DIR=/out -DVulkan_INCLUDE_DIR=/opt/vulkan-headers/include && cmake --build /build"
done
