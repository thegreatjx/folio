-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

-keep class app.folio.data.backup.** { *; }
-keep class app.folio.data.db.** { *; }
-keep class app.folio.core.ledger.** { *; }

-keep,includedescriptorclasses class app.folio.data.db.**$$serializer { *; }
-keep,includedescriptorclasses class app.folio.data.backup.**$$serializer { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keepclassmembers class app.folio.data.** {
    *** Companion;
}
-keepclasseswithmembers class app.folio.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Compile-only annotations referenced by androidx.security:security-crypto (Tink)
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
-dontwarn javax.annotation.Nullable
-dontwarn javax.annotation.concurrent.GuardedBy
