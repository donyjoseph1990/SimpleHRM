# Keep line numbers for readable Play Console crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Safety rule for Room generated classes under R8
-keep class * extends androidx.room.RoomDatabase { *; }
