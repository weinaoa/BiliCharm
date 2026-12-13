# LSPosed loads this name from META-INF/xposed/java_init.list, outside the DEX call graph.
-keep,allowoptimization class com.weinaoa.bilicharm.BiliCharmModule {
    public <init>();
    public void onPackageReady(io.github.libxposed.api.XposedModuleInterface$PackageReadyParam);
}

# Standalone ART cannot verify a BiliCharmModule-to-XposedInterface conversion
# without libxposed. Prevent R8 from narrowing the framework field and setter.
-keep,allowobfuscation class com.weinaoa.bilicharm.HookRuntime {
    private static io.github.libxposed.api.XposedInterface framework;
}
-keep,allowobfuscation class com.weinaoa.bilicharm.HookRuntime$Companion {
    public void initialize(io.github.libxposed.api.XposedInterface);
    private io.github.libxposed.api.XposedInterface api();
}

# Narrow, read-only installed-APK verification contracts used by device-tests.
# Keep their names and public entry points while optimizing their implementations;
# do not retain the whole module or any UI dependency package.
-keep,allowoptimization class com.weinaoa.bilicharm.Config { public *; }
-keep,allowoptimization class com.weinaoa.bilicharm.Config$Field { public *; }
-keep,allowoptimization class com.weinaoa.bilicharm.SettingsStore { public *; }
-keep,allowoptimization class com.weinaoa.bilicharm.SettingsStore$Imported { public *; }
-keep,allowoptimization class com.weinaoa.bilicharm.Merger$Options { public *; }
-keep,allowoptimization class com.weinaoa.bilicharm.ProtoAdapter { public *; }
-keep,allowoptimization class com.weinaoa.bilicharm.ProtoAdapter$Report { public *; }
-keep,allowoptimization class com.weinaoa.bilicharm.AirborneHook {
    public static java.lang.Object decorate(java.lang.Object, com.weinaoa.bilicharm.Config);
    public static void onConfigChanged(com.weinaoa.bilicharm.Config);
}
-keep,allowoptimization class com.weinaoa.bilicharm.DetailBackdropSource {
    public static final com.weinaoa.bilicharm.DetailBackdropSource INSTANCE;
    public android.view.View find(android.view.View, android.view.View);
}

# Host reflection contracts: these names refer to Bilibili's copies of shared
# Kotlin/AndroidX classes, not this APK's copies. R8 must not rewrite them to
# module-local obfuscated names. Keep names only; unused code can still shrink
# and retained implementations can still optimize. Access widening remains allowed
# so repackaged subclasses can extend package-private Kotlin facade classes.
# No dependency package is kept.
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.gestures.DefaultFlingBehavior { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.layout.PaddingKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.layout.RowKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.layout.SizeKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.layout.WindowInsets { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.layout.WindowInsetsKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.layout.WindowInsetsPaddingKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.layout.WindowInsetsPadding_androidKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.foundation.lazy.LazyListState { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.runtime.Composer { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.runtime.CompositionLocal { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.runtime.CompositionLocalMap { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.runtime.MutableState { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.runtime.SnapshotMutationPolicy { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.runtime.SnapshotStateKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.runtime.State { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.ComposedModifierKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.Modifier { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.draw.AlphaKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.draw.ClipKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.graphics.ColorKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.layout.LayoutModifierKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.layout.Measurable { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.layout.MeasureScope { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.layout.Placeable { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.layout.Placeable$PlacementScope { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.platform.AndroidCompositionLocals_androidKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.compose.ui.unit.Constraints { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.core.graphics.Insets { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.core.view.DisplayCutoutCompat { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.core.view.WindowInsetsCompat { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.core.view.WindowInsetsCompat$Builder { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.core.view.WindowInsetsCompat$Type { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.core.widget.NestedScrollView { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.databinding.ObservableLong { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.lifecycle.LiveData { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.preference.Preference { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.preference.PreferenceGroup { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.recyclerview.widget.RecyclerView { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class androidx.recyclerview.widget.RecyclerView$Adapter { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class kotlin.Unit { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class kotlin.collections.CollectionsKt__CollectionsKt { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class kotlin.coroutines.Continuation { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class kotlin.jvm.functions.Function0 { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class kotlin.jvm.functions.Function1 { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class kotlin.jvm.functions.Function2 { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class kotlin.jvm.functions.Function3 { *; }
-keep,allowshrinking,allowoptimization,allowaccessmodification class kotlinx.coroutines.flow.MutableStateFlow { *; }
