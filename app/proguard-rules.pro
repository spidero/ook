# commons-net
-dontwarn org.apache.commons.net.**

# Readable crash reports; R8 writes the matching mapping file into the bundle
-keepattributes SourceFile,LineNumberTable

# The UI shows the exception class name when an exception has no message
-keepnames class * extends java.lang.Throwable
