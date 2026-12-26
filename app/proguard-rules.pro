# FileFlow

# Serialização e rede do próprio app — mantenho tudo para eliminar risco
# de reflexão quebrada em build enxuto.
-keep class com.fileflow.** { *; }

# BouncyCastle (geração do certificado TLS local)
-dontwarn org.bouncycastle.**
-keep class org.bouncycastle.** { *; }

# kotlinx.serialization
-keepclassmembers class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**
