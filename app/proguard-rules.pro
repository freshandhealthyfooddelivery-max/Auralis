-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

-keep class com.auralis.app.** { *; }
-keepclassmembers class com.auralis.app.** { *; }

-keep class * extends android.app.Service { *; }
-keep class * extends android.content.BroadcastReceiver { *; }
-keep class * extends android.app.admin.DeviceAdminReceiver { *; }
-keep class * extends android.appwidget.AppWidgetProvider { *; }
-keep class * extends android.service.notification.NotificationListenerService { *; }
-keep class * extends android.service.quicksettings.TileService { *; }
-keep class * extends androidx.work.Worker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

-dontwarn android.hardware.**
-dontwarn android.service.**
