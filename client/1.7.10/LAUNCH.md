# Building for Minecraft 1.7.10

You need Windows x64, JDK 21 and 25, Git, CMake, Ninja, the Visual Studio C++ build tools and the Vulkan SDK.

From this folder:

```powershell
$env:JDK21 = '<jdk-21>'
$env:VULKAN_SDK = '<vulkan-sdk>'
$jdk25 = '<jdk-25>'

# mods
$env:JAVA_HOME = $env:JDK21
.\mods\gradlew.bat -p mods build

# renderer
$env:JAVA_HOME = $jdk25
.\vulkan\build-native.bat
.\vulkan\gradlew.bat -p vulkan build -x configureNative -x buildNative "-Porg.gradle.java.installations.paths=$env:JDK21,$jdk25"
```
