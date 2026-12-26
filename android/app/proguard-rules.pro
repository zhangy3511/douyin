# 默认不开启混淆（isMinifyEnabled = false）。
# 若开启混淆，需保留 JS 桥接类与方法（@JavascriptInterface）：
-keepclassmembers class com.streakkeeper.app.AutomationEngine$Bridge {
    @android.webkit.JavascriptInterface <methods>;
}
