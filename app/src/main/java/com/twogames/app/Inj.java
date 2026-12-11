package com.twogames.app;

import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.lang.reflect.Method;

import rikka.shizuku.ShizukuBinderWrapper;

/** Injeta toques e teclas em um display específico (via Shizuku). */
final class Inj {
    private static final String TAG = "TwoGames";
    private static Object im;
    private static Method inject;
    private static Method setDisplayId;

    private Inj() {}

    private static synchronized void init() throws Exception {
        if (im != null) return;
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder b = (IBinder) sm.getMethod("getService", String.class).invoke(null, "input");
        IBinder wrapped = new ShizukuBinderWrapper(b);
        Class<?> stub = Class.forName("android.hardware.input.IInputManager$Stub");
        Object o = stub.getMethod("asInterface", IBinder.class).invoke(null, wrapped);
        Class<?> iface = Class.forName("android.hardware.input.IInputManager");
        for (Method m : iface.getMethods()) {
            if (!m.getName().equals("injectInputEvent")) continue;
            int n = m.getParameterCount();
            if (n == 2 || n == 3) {
                inject = m;
                break;
            }
        }
        if (inject == null) throw new NoSuchMethodException("injectInputEvent");
        setDisplayId = InputEvent.class.getMethod("setDisplayId", int.class);
        im = o;
    }

    private static void send(InputEvent e, int display) throws Exception {
        init();
        setDisplayId.invoke(e, display);
        if (inject.getParameterCount() == 2) {
            inject.invoke(im, e, 0);
        } else {
            inject.invoke(im, e, 0, -1);
        }
    }

    static void touch(MotionEvent e, int display) {
        try {
            send(e, display);
        } catch (Throwable t) {
            Log.w(TAG, "touch falhou", t);
        }
    }

    static void key(int code, int display) {
        try {
            long t = SystemClock.uptimeMillis();
            for (int action : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
                KeyEvent k = new KeyEvent(t, t, action, code, 0, 0,
                        KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD);
                send(k, display);
            }
        } catch (Throwable t) {
            Log.w(TAG, "tecla falhou", t);
        }
    }
}
