# R8: csak a külső könyvtárakat zsugorítjuk/optimalizáljuk (itt van a Compose is), a saját kódot nem.
# A saját csomag teljes egészében marad: a Gson, a Room és a Retrofit tükrözéssel éri el az adatosztályokat.
-keep class com.example.tippscores.** { *; }

# Nem tördeljük el a neveket: a hibanaplók és a Gson mezőnevei olvashatók maradnak.
-dontobfuscate

-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,SourceFile,LineNumberTable

# Gson: a TypeToken általános típusa kell
-keep class * extends com.google.gson.reflect.TypeToken
-keep class com.google.gson.stream.** { *; }

# Retrofit / OkHttp ismert, ártalmatlan hiányzó osztályok
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn kotlin.Unit
-dontwarn retrofit2.KotlinExtensions
-dontwarn retrofit2.KotlinExtensions$*
