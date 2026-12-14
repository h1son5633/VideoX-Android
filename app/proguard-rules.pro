# 协程 Main 调度器 ServiceLoader 注册（Alec 闪退教训，显式保留）
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keep class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory

# Compose / 生命周期标准保留（多数已被 consumer rules 覆盖，写明防回归）
-keep class androidx.compose.runtime.** { *; }
-dontwarn org.jetbrains.annotations.**
