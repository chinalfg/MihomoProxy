# R8 瘦身规则：只保 JNI / gomobile / WebView 桥，其余让 R8 删死代码、混淆。

# gomobile 生成的 Java 绑定与 Go 运行时桥：类名/方法名与 .so 里 JNI 符号一一对应，不能改名不能删
-keep class mobilebox.** { *; }
-keep class go.** { *; }

# 联通验证页 JS 桥：页面按方法名回调
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# AndroidSVG 解析走反射兜底，整包保留（体积小）
-keep class com.caverock.androidsvg.** { *; }

# 应用自身入口组件已由 Manifest 规则保留；native 方法默认规则保留
-keepclasseswithmembernames class * {
    native <methods>;
}
