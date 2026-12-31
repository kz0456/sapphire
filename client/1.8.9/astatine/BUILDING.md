# Building the renderer

You need Windows x64, JDK 21 and 25, Git, CMake, Ninja, the Visual Studio 2022 C++ build tools and the Vulkan SDK.

1. Set `VULKAN_SDK` and `JDK21`, then run `build-native.bat`.
2. Set `JAVA_HOME` to JDK 25 and run:

   ```
   gradlew build -x configureNative -x buildNative "-Porg.gradle.java.installations.paths=<jdk-21>,<jdk-25>"
   ```

The jar is in `build/libs`.

If the compiler fails with C1083, move the source to a shorter path. If you have MinGW, take it off your `PATH` first.

For Linux, run `client/shared/renderer/linux/build.sh <output folder>` on Linux with podman.
