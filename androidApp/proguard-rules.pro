-repackageclasses ''
-allowaccessmodification

-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-keep class fr.husi.** { *;}

# Clean Kotlin
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
    static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
    static void checkFieldIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
    static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
    static void checkNotNull(java.lang.Object);
    static void checkNotNull(java.lang.Object, java.lang.String);
    static void checkNotNullParameter(java.lang.Object, java.lang.String);
    static void throwUninitializedPropertyAccessException(java.lang.String);
}

# ini4j
-keep public class org.ini4j.spi.** { <init>(); }

-dontobfuscate
-keepattributes SourceFile

-dontwarn java.beans.BeanInfo
-dontwarn java.beans.FeatureDescriptor
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor
-dontwarn java.beans.Transient
-dontwarn java.beans.VetoableChangeListener
-dontwarn java.beans.VetoableChangeSupport
-dontwarn java.beans.PropertyVetoException
-dontwarn android.app.ActivityThread
-dontwarn kotlinx.parcelize.Parcelize

# BouncyCastleProvider discovers algorithm $Mappings classes and JCA/JCE service
# implementations by class name via reflection (ClassUtil.loadClass / Provider.Service),
# and BCJSSE loads session/trust-manager adapters reflectively.
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.pqc.jcajce.provider.** { *; }
-keep class org.bouncycastle.jsse.** { *; }
-dontwarn javax.naming.**

# kotlinx-datetime 0.9.0 JvmTimeZone.toString() calls java.time.zone.ZoneRulesProvider.getVersions(),
# which is not in Android's public SDK android.jar; core library desugaring rewrites it to j$.time.zone.ZoneRulesProvider.
-dontwarn java.time.zone.ZoneRulesProvider
