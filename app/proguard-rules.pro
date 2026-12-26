# FocusStudy ProGuard rules — minimal keeps for Android manifest entry points
-keepattributes *Annotation*
-keep class com.focusstudy.app.service.FocusBlockerService { public <init>(); }
-keep class com.focusstudy.app.service.FocusTimerService { public <init>(); }
-keep class com.focusstudy.app.service.BlockedAppActivity { public <init>(); }
