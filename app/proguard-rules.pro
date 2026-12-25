# PicSift R8 rules.
#
# Deliberately short. Every library here ships its own consumer rules, so adding blanket -keep rules
# would only defeat the shrinking we turned R8 on for. Anything listed below is here because
# something breaks without it, not as a precaution.

# Room generates an implementation class that is looked up reflectively by name at runtime.
-keep class com.evernerve.picsift.data.db.PicSiftDatabase_Impl { *; }

# WorkManager instantiates workers reflectively from a class name stored in its database, so the
# constructor signature must survive obfuscation or an enqueued export fails after an update.
-keep class com.evernerve.picsift.work.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Media3's Transformer selects codecs and effects reflectively. Its own rules cover most of it; this
# keeps the entry points we call directly.
-keep class androidx.media3.transformer.** { *; }

# Line numbers in a stack trace are the difference between a fixable crash report and a useless one.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
