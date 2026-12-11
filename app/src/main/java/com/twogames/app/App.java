package com.twogames.app;

import android.app.Application;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Libera o acesso por reflexão às APIs internas usadas para injetar toques.
        try {
            HiddenApiBypass.addHiddenApiExemptions("L");
        } catch (Throwable ignored) {
        }
    }
}
