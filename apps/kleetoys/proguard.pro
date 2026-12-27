# Samsung TileService uzantilari: SDK'da yok, framework ada gore cagirir
-keep class com.klee.toys.LedTileService { public *; }
-keep class com.klee.toys.Xled { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.camera.**
-dontwarn com.google.zxing.**
-dontwarn javax.annotation.Nullable
# SystemUI (KleeDetail) ada gore yukler
-keep class com.klee.toys.QsDetailView { public <init>(android.content.Context); }
