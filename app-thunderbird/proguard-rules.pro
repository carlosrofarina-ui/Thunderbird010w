# Add project specific ProGuard rules here.

# Fork MandAI: a ofuscação do R8 fica LIGADA no build de release para dificultar
# engenharia reversa (renomeia classes, métodos e campos). O projeto original usava
# -dontobfuscate; aqui ele foi removido. Isso só vale para builds de release/beta/daily
# (minify=true); o APK de teste (fullDebug) não é afetado.
-allowaccessmodification

# Preserve the line number information for debugging stack traces, and keep a reference
# to the original source file so crash stacks remain mappable via mapping.txt.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Library specific rules
-dontnote android.net.http.*
-dontnote org.apache.commons.codec.**
-dontnote org.apache.http.**
-dontnote com.squareup.moshi.**
-dontnote com.github.amlcurran.showcaseview.**
-dontnote de.cketti.safecontentresolver.**
-dontnote com.tokenautocomplete.**

-dontwarn okio.**
-dontwarn com.squareup.moshi.**

# Glide
-keep public class * extends com.bumptech.glide.module.AppGlideModule
-keep public class * extends com.bumptech.glide.module.LibraryGlideModule
-keep public enum com.bumptech.glide.load.ImageHeaderParser$** {
  **[] $VALUES;
  public *;
}

# Project specific rules
-dontnote com.fsck.k9.ui.messageview.**
-dontnote com.fsck.k9.view.**

-assumevalues class * extends android.view.View {
    boolean isInEditMode() return false;
}

-keep public class org.openintents.openpgp.**

-keepclassmembers class * extends androidx.appcompat.widget.SearchView {
    public <init>(android.content.Context);
}

-keep class com.fsck.k9.mail.oauth.XOAuth2Response { *; }

# okhttp rules
# see: https://github.com/square/okhttp/blob/master/okhttp/src/main/resources/META-INF/proguard/okhttp3.pro

# JSR 305 annotations are for embedding nullability information.
-dontwarn javax.annotation.**

# A resource is loaded with a relative path so the package of this class must be preserved.
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Animal Sniffer compileOnly dependency to ensure APIs are compatible with older versions of Java.
-dontwarn org.codehaus.mojo.animal_sniffer.*

# OkHttp platform used only on JVM and when Conscrypt dependency is available.
-dontwarn okhttp3.internal.platform.ConscryptPlatform

# ---- Fork MandAI: kotlinx.serialization ----
# O arquivo original só tinha -dontwarn, insuficiente quando a ofuscação está ligada.
# Regras oficiais da kotlinx.serialization para manter os serializers gerados.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

# Mantém o campo Companion das classes @Serializable.
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# Mantém serializer() nos Companion das classes @Serializable.
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

# Mantém INSTANCE.serializer() de objects @Serializable.
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

-dontwarn kotlinx.serialization.**

# DTOs serializados do cliente de IA do fork (aninhados em OpenAiCompatibleChatClient).
-keepclassmembers class net.thunderbird.feature.ai.internal.client.OpenAiCompatibleChatClient$* {
    *;
}
# Rotas de navegação serializadas do fork.
-keep,includedescriptorclasses class net.thunderbird.feature.ai.navigation.** { *; }

# ---- Fork MandAI: componentes instanciados pelo Android por nome ----
# O AndroidManifest já preserva os componentes, mas mantemos o nome por segurança.
-keep class com.fsck.k9.ui.notification.AiSummaryNotificationReceiver { <init>(); }
-dontwarn org.apache.http.client.methods.CloseableHttpResponse
-dontwarn org.slf4j.impl.StaticLoggerBinder

-keep,allowshrinking class com.tokenautocomplete.TokenCompleteTextView

# Moshi's EnumJsonAdapter uses Class.getField() to map JSON strings to enum constants.
# R8's enum optimization rewrites switch statements to use ordinals, making enum fields
# appear unused, which causes R8 to strip them. This rule preserves all enum constants
# so Moshi can deserialize them at runtime (e.g. via PendingCommandSerializer).
-keep class net.thunderbird.core.common.mail.Flag { *; }

# Moshi uses reflection to read field types. R8 can rewrite List/Map to ArrayList/HashMap,
# which breaks Moshi's collection interface requirement.
-keep class com.fsck.k9.controller.MessagingControllerCommands$* { *; }
