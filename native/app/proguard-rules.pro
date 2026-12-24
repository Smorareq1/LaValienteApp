# SQLCipher llama a sus clases Java desde código nativo, por nombre.
-keep class net.zetetic.database.** { *; }
-dontwarn org.slf4j.**
# Trazas de error legibles.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
