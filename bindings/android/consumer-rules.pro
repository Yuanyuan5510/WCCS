# Keep the JNI entry points and the public wrapper reachable after shrinking.
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class io.github.yuanyuan5510.wccs.Wccs { *; }
-keep class io.github.yuanyuan5510.wccs.WccsException { *; }
