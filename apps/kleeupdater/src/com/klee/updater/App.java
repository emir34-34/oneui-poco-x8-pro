package com.klee.updater;

/** Surec her basladiginda gunluk is kurulu mu diye bakar. */
public class App extends android.app.Application {
    @Override public void onCreate() { super.onCreate(); Updater.get(this).schedule(false); }
}
