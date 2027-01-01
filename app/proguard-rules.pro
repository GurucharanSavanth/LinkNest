# Libraries bring their own consumer rules; add a rule here only for something R8 cannot see.

# Keep line numbers for crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Enum constant names are persisted in Room, DataStore and backup files.
-keep enum com.linknest.core.model.** { *; }
