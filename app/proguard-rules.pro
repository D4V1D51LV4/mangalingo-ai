# Minificação desativada no MVP. Regras mantidas para quando for ativada.
-keep class com.anthropic.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn org.slf4j.**
-keepclassmembers class com.mangalingo.ai.browser.JsBridge { @android.webkit.JavascriptInterface <methods>; }
