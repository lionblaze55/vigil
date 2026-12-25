# Vigil uses no reflection of its own. Media3 and Compose ship their own keep rules.
# Names stay as they are in the code, so a crash or an error in a shared log can be read as it is.
-dontobfuscate
# Kept readable on purpose: crash reports from release builds stay easy to follow.
-keepattributes SourceFile,LineNumberTable
