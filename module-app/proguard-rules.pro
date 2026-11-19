# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

-ignorewarnings
-optimizationpasses 10
-dontusemixedcaseclassnames
-dontoptimize
-verbose
-overloadaggressively
-allowaccessmodification
-adaptclassstrings
-adaptresourcefilecontents

-renamesourcefileattribute P
-keepattributes SourceFile,Signature,LineNumberTable

# Beans passed through Intent extras are java.io.Serializable, preserve their serialization members
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static *** throwUninitializedProperty(...);
    public static *** throwUninitializedPropertyAccessException(...);
}

-keep class * extends android.app.Activity

# ViewBindingBuilder.fromGeneric reads the binding type from the dialog's generic superclass
-keep,allowobfuscation,allowshrinking,allowoptimization class com.fankes.apperrortracker.ui.dialog.base.BaseSystemDialog
-keep,allowobfuscation,allowshrinking,allowoptimization class * extends com.fankes.apperrortracker.ui.dialog.base.BaseSystemDialog
-keep class * implements androidx.viewbinding.ViewBinding {
    <init>();
    *** bind(android.view.View);
    *** inflate(...);
}

# LSPosed loads the module using an injected class loader, and cannot discover the Main dispatcher via META-INF/services
# The R8 rules for kotlinx-coroutines-android assume that the ServiceLoader has been optimized, thus preserving its Android fast load path
-assumevalues class kotlinx.coroutines.internal.MainDispatcherLoader {
    boolean FAST_SERVICE_LOADER_ENABLED return true;
}
-keep class kotlinx.coroutines.internal.MainDispatcherLoader {*;}
-keep class kotlinx.coroutines.internal.FastServiceLoader {*;}
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory {*;}