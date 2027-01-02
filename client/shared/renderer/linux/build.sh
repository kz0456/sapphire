#!/bin/bash
# Builds the renderer of both versions with podman: build.sh <output folder> [folder to keep the build in]
set -euo pipefail
mkdir -p "$1"
out=$(realpath "$1") here=$(dirname "$(realpath "$0")")
source=$(realpath "$here/../../../..")
podman build -t sapphire-renderer -f "$here/Containerfile" "$here"
image=$(podman image inspect -f '{{.Id}}' sapphire-renderer)
for target in 1.8.9:client/1.8.9/astatine/native 1.7.10:client/1.7.10/vulkan/native; do
  version=${target%%:*}
  mkdir -p "$out/$version"
  keep=()
  if [ -n "${2:-}" ]; then
    # another image means other compilers
    mkdir -p "$2/$image/$version"
    keep=(-v "$(realpath "$2/$image/$version"):/build")
  fi
  podman run --rm -v "$source:/src:ro" -v "$out/$version:/out" "${keep[@]}" sapphire-renderer bash -c \
    "cmake -G Ninja -S /src/${target#*:} -B /build -DCMAKE_BUILD_TYPE=Release -DASTATINE_OUTPUT_DIR=/build/out -DVulkan_INCLUDE_DIR=/opt/vulkan-headers/include && cmake --build /build && cp -r /build/out/. /out/"
done
