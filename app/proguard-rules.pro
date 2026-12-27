# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.schedule.rachelding.**$$serializer { *; }
-keepclassmembers class com.schedule.rachelding.** { *** Companion; }
-keepclasseswithmembers class com.schedule.rachelding.** { kotlinx.serialization.KSerializer serializer(...); }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Parcly's background engine discovers the plugin registrant by name.
-keep class io.flutter.plugins.GeneratedPluginRegistrant { *; }
# This is a single APK: never install a dynamic Play Store feature.
-keep class !io.flutter.embedding.android.FlutterPlayStoreSplitApplication,!io.flutter.embedding.engine.deferredcomponents.PlayStoreDeferredComponentManager**,io.flutter.** { *; }
-checkdiscard class io.flutter.embedding.android.FlutterPlayStoreSplitApplication
-checkdiscard class io.flutter.embedding.engine.deferredcomponents.PlayStoreDeferredComponentManager
# Optional classes referenced only from the discarded split installer.
-dontwarn com.google.android.play.core.splitcompat.SplitCompatApplication
-dontwarn com.google.android.play.core.splitinstall.SplitInstallException
-dontwarn com.google.android.play.core.splitinstall.SplitInstallManager
-dontwarn com.google.android.play.core.splitinstall.SplitInstallManagerFactory
-dontwarn com.google.android.play.core.splitinstall.SplitInstallRequest$Builder
-dontwarn com.google.android.play.core.splitinstall.SplitInstallRequest
-dontwarn com.google.android.play.core.splitinstall.SplitInstallSessionState
-dontwarn com.google.android.play.core.splitinstall.SplitInstallStateUpdatedListener
-dontwarn com.google.android.play.core.tasks.OnFailureListener
-dontwarn com.google.android.play.core.tasks.OnSuccessListener
-dontwarn com.google.android.play.core.tasks.Task
-keep class com.dexterous.flutterlocalnotifications.models.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Android notification small icon is referenced from the embedded Dart entry point.
-keep class com.aggapp.app.ui.ParclyWebActivity { *; }
-keep class com.aggapp.app.ui.PickupReminderWorker { public <init>(...); }
-keep class com.schedule.rachelding.notify.ClassBoundaryWorker { public <init>(...); }
