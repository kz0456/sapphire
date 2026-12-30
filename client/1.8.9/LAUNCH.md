# Building for Minecraft 1.8.9

You need Windows x64, JDK 21 and 25, Git, CMake 3.24 or later, Ninja, the Visual Studio C++ build tools and the Vulkan SDK.

From this folder:

```powershell
$env:JDK21 = '<jdk-21>'
$env:JAVA_HOME = $env:JDK21
foreach ($mod in Get-ChildItem mods/*-ornithe -Directory) {
    .\mods\gradlew.bat -p $mod.FullName build
    if ($LASTEXITCODE) { throw "Build failed for $($mod.Name)" }
}
$env:JAVA_HOME = '<jdk-25>'
$env:VULKAN_SDK = '<sdk-root>'
.\astatine\build-native.bat
if ($LASTEXITCODE) { throw 'Astatine native build failed' }
.\astatine\gradlew.bat -p astatine build -x configureNative -x buildNative "-Porg.gradle.java.installations.paths=$env:JDK21,$env:JAVA_HOME"
```

The jars are in `mods/*-ornithe/build/libs` and `astatine/build/libs`. [profile.json](launch/profile.json) lists the ones the game needs.

## Starting the game

Run Java 25 from the `game` folder with the arguments in [jvmargs.txt](launch/jvmargs.txt), followed by:

```text
--enable-native-access=ALL-UNNAMED
-Xmx<heap-size>
-Djava.library.path=<natives folder>
-Dfabric.addMods=<mod jars, separated by semicolons>
-cp
<libraries from classpath.txt, separated by semicolons>
net.fabricmc.loader.impl.launch.knot.KnotClient
--version Sapphire
--gameDir <game folder>
--assetsDir <assets folder>
--assetIndex 1.8
--username <name>
--uuid <uuid>
--accessToken <token>
--userProperties {}
--userType <account type>
```
