package net.dya.carrierstatusbar;

import android.app.ActivityManager;
import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.SubscriptionManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.ViewParent;
import android.widget.TextView;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * One UI 7, 8.5 and 9 write the status bar clock text in one place only,
 * QSClockIndicatorView.notifyTimeChanged(QSClockBellSound). While the launcher is on top, this
 * writes the carrier name into that same view and skips the time. Font, size, tint, position and
 * the space reserved next to the notification icons stay Samsung's, because all of them are
 * derived from the view itself (PhoneStatusBarClockManager.getClockWidth() measures its text).
 *
 * The name is the one CarrierTextController hands to the lock screen. Everything is event driven:
 * no polling, no extra receivers, no extra views.
 *
 * All state is touched on the main thread, except where marked volatile.
 */
public final class Hook implements IXposedHookLoadPackage {
    private static final String TAG = "CarrierStatusBar";
    private static final String SYSTEMUI = "com.android.systemui";
    private static final String CLOCK = "com.android.systemui.statusbar.policy.QSClockIndicatorView";
    private static final String SOUND = "com.android.systemui.statusbar.policy.QSClockBellSound";
    private static final String REPLAYED_SOUND = "lastQSClockBellSound";
    private static final String CARRIER_CALLBACK = "com.android.keyguard.CarrierTextController$1";
    private static final String CARRIER_INFO =
            "com.android.keyguard.CarrierTextManager$CarrierTextCallbackInfo";
    private static final String KEYGUARD_BAR =
            "com.android.systemui.statusbar.phone.KeyguardStatusBarView";
    private static final String TASKS =
            "com.android.systemui.shared.system.TaskStackChangeListeners";
    private static final String TASK_LISTENER =
            "com.android.systemui.shared.system.TaskStackChangeListener";

    /** Written by the KernelSU module. Token = boot_count, so it expires at the next reboot. */
    private static final String SET_TOKEN = "carrier_statusbar_token";
    private static final String SET_CARRIER = "carrier_statusbar_carrier";
    private static final String SET_SHOW = "carrier_statusbar_show";

    // Hidden constants from android.app.WindowConfiguration.
    private static final int ACTIVITY_TYPE_HOME = 2;
    private static final int WINDOWING_MODE_PINNED = 2;
    private static final int WINDOWING_MODE_FREEFORM = 5;

    /** Longest name, as a share of the screen width. The rest is for icons and the cutout. */
    private static final float MAX_WIDTH = 0.4f;

    /** Longer than the app switch animations. */
    private static final long SETTLE_MS = 700;

    private static final Set<String> logged = ConcurrentHashMap.newKeySet();

    private final Set<TextView> clocks = Collections.newSetFromMap(new WeakHashMap<>());
    private ClassLoader loader;
    private Context context;
    /** Set in start(): LSPosed creates this object before the process has a main looper. */
    private Handler main;
    private Object lastSound;
    /** One UI 8.5 and 9: the time event that the clock replays when the window insets change. */
    private boolean replaysSound;
    private final Runnable checkHome = () -> guard("home", this::queryHome);

    private volatile boolean active;
    private volatile boolean everywhere;
    private boolean home;
    private String mode = "lockscreen";

    private String lockText = "";
    private boolean airplane;
    private CharSequence[] names = {};
    private int[] subIds = {};
    /** What the clock view shows instead of the time; empty means "show the time". */
    private String carrier = "";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!SYSTEMUI.equals(lpparam.packageName) || !SYSTEMUI.equals(lpparam.processName)) return;
        loader = lpparam.classLoader;
        try {
            // Resolve everything first, so a different SystemUI build gets no hook at all.
            XposedHelpers.getStaticObjectField(XposedHelpers.findClass(TASKS, loader), "INSTANCE");
            XposedHelpers.findClass(TASK_LISTENER, loader);
            XposedHelpers.findClass(KEYGUARD_BAR, loader);
            Class<?> clockClass = XposedHelpers.findClass(CLOCK, loader);
            clockClass.getDeclaredMethod("notifyTimeChanged",
                    XposedHelpers.findClass(SOUND, loader));
            replaysSound = Arrays.stream(clockClass.getDeclaredFields())
                    .anyMatch(field -> field.getName().equals(REPLAYED_SOUND));

            XposedHelpers.findAndHookMethod(CARRIER_CALLBACK, loader, "updateCarrierInfo",
                    CARRIER_INFO, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            guard("carrier", () -> onCarrier(param.thisObject, param.args[0]));
                        }
                    });
            XposedHelpers.findAndHookMethod(CLOCK, loader, "notifyTimeChanged",
                    SOUND, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            guard("clock", () -> {
                                if (onTime((TextView) param.thisObject, param.args[0])) {
                                    param.setResult(null);
                                }
                            });
                        }
                    });
            log("hooks installed");
        } catch (Throwable t) {
            log("hooks NOT installed, SystemUI left unmodified: " + t);
        }
    }

    /** Runs instead of the clock update. Returns false to let Samsung write the time. */
    private boolean onTime(TextView clock, Object sound) {
        clocks.add(clock);
        lastSound = sound;
        if (context == null) start(clock.getContext());
        if (!active || !(everywhere || home) || carrier.isEmpty()) return false;

        // Normally stored by the skipped method. An old one would bring back an old time.
        if (replaysSound) XposedHelpers.setObjectField(clock, REPLAYED_SOUND, sound);
        float max = clock.getResources().getDisplayMetrics().widthPixels * MAX_WIDTH;
        String text = TextUtils.ellipsize(carrier, clock.getPaint(), max,
                TextUtils.TruncateAt.END).toString();
        if (!TextUtils.equals(text, clock.getText())) clock.setText(text);
        // The time stays available to TalkBack.
        clock.setContentDescription(carrier + ", "
                + XposedHelpers.getObjectField(sound, "TimeContentDescription"));
        // Samsung only pads the clock when it also shows the date.
        clock.setPaddingRelative(0, clock.getPaddingTop(), 0, 0);
        return true;
    }

    /** Called with the first clock update, when a context and all of SystemUI are available. */
    private void start(Context c) {
        context = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        main = new Handler(Looper.getMainLooper());
        ContentResolver resolver = context.getContentResolver();
        ContentObserver observer = new ContentObserver(main) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                guard("settings", () -> readSettings());
            }
        };
        for (String key : new String[] {SET_TOKEN, SET_CARRIER, SET_SHOW}) {
            resolver.registerContentObserver(Settings.Global.getUriFor(key), false, observer);
        }

        Class<?> type = XposedHelpers.findClass(TASK_LISTENER, loader);
        Object listener = Proxy.newProxyInstance(loader, new Class<?>[] {type},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "equals": return proxy == args[0];
                        case "hashCode": return System.identityHashCode(proxy);
                        case "toString": return TAG + ".TaskListener";
                        case "onTaskMovedToFront":  // main thread, immediate
                            if (args != null) guard("front", () -> onTaskToFront(args[0]));
                            return null;
                        case "onTaskStackChangedBackground":  // binder thread
                            checkHomeSoon();
                            return null;
                        default: return null;
                    }
                });
        XposedHelpers.callMethod(XposedHelpers.getStaticObjectField(
                XposedHelpers.findClass(TASKS, loader), "INSTANCE"),
                "registerTaskStackListener", listener);
        readSettings();
    }

    private void readSettings() {
        ContentResolver r = context.getContentResolver();
        String token = Settings.Global.getString(r, SET_TOKEN);
        // Global.BOOT_COUNT grows at every boot. If the module did not start this time, because it
        // is disabled or removed, the token is old and the clock is left alone.
        active = token != null
                && token.equals(Settings.Global.getString(r, Settings.Global.BOOT_COUNT));
        String wanted = Settings.Global.getString(r, SET_CARRIER);
        mode = wanted == null ? "lockscreen" : wanted;
        everywhere = "always".equals(Settings.Global.getString(r, SET_SHOW));
        log("active=" + active + " carrier=" + mode + " show=" + (everywhere ? "always" : "home"));
        queryHome();
        carrier = pickCarrier();
        refresh();
    }

    // ---- Launcher detection -------------------------------------------------------------------

    private void onTaskToFront(Object task) {
        if (countsForHome(task)) setHome(isHome(task));
        checkHomeSoon();
    }

    /**
     * Asks now and once more when the switch has settled, both on the main thread. An answer from
     * another thread could arrive late and overwrite a newer one, and nothing would correct it.
     */
    private void checkHomeSoon() {
        if (!active || everywhere) return;
        main.removeCallbacks(checkHome);
        main.post(checkHome);
        main.postDelayed(checkHome, SETTLE_MS);
    }

    private void queryHome() {
        if (!active || everywhere) return;
        @SuppressWarnings("deprecation")  // SystemUI holds the permission this needs
        List<ActivityManager.RunningTaskInfo> tasks =
                context.getSystemService(ActivityManager.class).getRunningTasks(10);
        // Behind the lock screen no task is visible; the first one is what unlocking reveals.
        ActivityManager.RunningTaskInfo top = null;
        for (ActivityManager.RunningTaskInfo task : tasks) {
            if (!countsForHome(task)) continue;
            // Unlike isVisible, this is already false for an app that is still animating away.
            boolean visible = XposedHelpers.getBooleanField(task, "isVisibleRequested");
            if (top == null || visible) top = task;
            if (visible) break;
        }
        if (top != null) setHome(isHome(top));
    }

    /** Pop-up windows and picture-in-picture float above the launcher, so they do not count. */
    private static boolean countsForHome(Object task) {
        int windowing = (Integer) XposedHelpers.callMethod(task, "getWindowingMode");
        return XposedHelpers.getIntField(task, "displayId") == 0
                && windowing != WINDOWING_MODE_PINNED && windowing != WINDOWING_MODE_FREEFORM;
    }

    private static boolean isHome(Object task) {
        return (Integer) XposedHelpers.callMethod(task, "getActivityType") == ACTIVITY_TYPE_HOME;
    }

    private void setHome(boolean value) {
        if (home == value) return;
        home = value;
        refresh();
    }

    // ---- Carrier name -------------------------------------------------------------------------

    /** Samsung calls this for every SIM, eSIM, network, roaming and airplane mode change. */
    private void onCarrier(Object callback, Object info) {
        TextView label = (TextView) XposedHelpers.getObjectField(
                XposedHelpers.getObjectField(callback, "this$0"), "mView");
        if (!isInKeyguardBar(label)) return;  // the PIN screen has its own label

        // The label's transformation is what the lock screen really draws (single line, caps).
        CharSequence text = label.getText();
        if (label.getTransformationMethod() != null) {
            text = label.getTransformationMethod().getTransformation(text, label);
        }
        lockText = clean(text);
        airplane = XposedHelpers.getBooleanField(info, "airplaneMode");
        CharSequence[] list = (CharSequence[]) XposedHelpers.getObjectField(info, "listOfCarriers");
        int[] ids = (int[]) XposedHelpers.getObjectField(info, "subscriptionIds");
        names = list == null ? new CharSequence[0] : list;
        subIds = ids == null ? new int[0] : ids;

        String picked = pickCarrier();
        if (picked.equals(carrier)) return;
        carrier = picked;
        refresh();
    }

    private static boolean isInKeyguardBar(View view) {
        for (ViewParent p = view.getParent(); p != null; p = p.getParent()) {
            if (KEYGUARD_BAR.equals(p.getClass().getName())) return true;
        }
        return false;
    }

    private String pickCarrier() {
        String picked = "";
        // In airplane mode the per-SIM names are stale; the lock screen text is not.
        if (!airplane) {
            switch (mode) {
                case "data":
                    int sub = SubscriptionManager.getActiveDataSubscriptionId();
                    if (!SubscriptionManager.isValidSubscriptionId(sub)) {
                        sub = SubscriptionManager.getDefaultDataSubscriptionId();
                    }
                    picked = nameOf(SubscriptionManager.getSlotIndex(sub));
                    break;
                case "sim1": picked = nameOf(0); break;
                case "sim2": picked = nameOf(1); break;
                case "both":
                    List<String> both = new ArrayList<>();
                    for (int slot = 0; slot < 2; slot++) {
                        if (!nameOf(slot).isEmpty()) both.add(nameOf(slot));
                    }
                    picked = String.join(" | ", both);
                    break;
                default: break;
            }
        }
        // Empty slot, no SIM or no service: say what the lock screen says.
        return picked.isEmpty() ? lockText : picked;
    }

    private String nameOf(int slot) {
        for (int i = 0; i < Math.min(names.length, subIds.length); i++) {
            if (slot >= 0 && SubscriptionManager.getSlotIndex(subIds[i]) == slot) {
                return clean(names[i]);
            }
        }
        return "";
    }

    private static String clean(CharSequence text) {
        return text == null ? "" : text.toString().trim();
    }

    // -------------------------------------------------------------------------------------------

    /** Re-runs the clock's own update, which then passes through onTime(). */
    private void refresh() {
        if (lastSound == null) return;
        for (TextView clock : new ArrayList<>(clocks)) {
            if (clock.isAttachedToWindow()) {
                XposedHelpers.callMethod(clock, "notifyTimeChanged", lastSound);
            }
        }
    }

    /** A failure here must never reach SystemUI: log it once and keep the stock behaviour. */
    private static void guard(String what, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (logged.add(what)) log("error in " + what + ", stock behaviour kept: " + t);
        }
    }

    private static void log(String message) {
        Log.i(TAG, message);
        XposedBridge.log(TAG + ": " + message);
    }
}
