package pt.molduratv;

import android.app.Application;

/** Leaves a short private trace of an unexpected failure, then lets Android handle it normally. */
public final class MolduraApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Thread.UncaughtExceptionHandler system=Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error)-> {
            try { new Diagnostics(this).crash(error); } catch(Throwable ignored) { /* Never mask the original failure. */ }
            if(system!=null) system.uncaughtException(thread,error);
        });
    }
}
