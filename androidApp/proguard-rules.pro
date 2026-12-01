# Preserve source file and line numbers for production crash stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep runtime-visible annotations used by serialization and Compose.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

# Keep kotlinx.serialization Companion / serializer accessors on DTOs.
-keepclassmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
