package app.kiloquest.wear.qa;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.app.KeyguardManager;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.text.Layout;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Test-only characterization, not the desired UX or a TalkBack focus test. */
public final class PrivacyRecreationProbe extends Instrumentation {
    private static final String ACTIVITY = "app.kiloquest.wear.WearActivity";
    private static final String DEBUG_APP = "cloud.kluth.kiloquest.wear.debug";

    private boolean largeFont;
    private boolean windowDiagnosis;
    private float expectedFontScale;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        largeFont = arguments != null && "large-font".equals(arguments.getString("check"));
        windowDiagnosis = arguments != null && "window-diagnosis".equals(arguments.getString("check"));
        expectedFontScale = largeFont && "normal".equals(arguments.getString("font")) ? 1f : 1.24f;
        start();
    }

    @Override public void onStart() {
        Bundle status = new Bundle();
        status.putString("class", PrivacyRecreationProbe.class.getName());
        status.putString("test", windowDiagnosis ? "observeWearFocusWithoutInput" : largeFont ? "disclosureTextAtLargeFont" : "characterizesOfflineDisclosureRecreation");
        status.putInt("numtests", 1);
        status.putInt("current", 1);
        sendStatus(1, new Bundle(status));
        Bundle result = new Bundle();
        try {
            if (windowDiagnosis) {
                observeWindow(result);
                result.putString("privacy_focus_diagnosis", "CAPTURED_NO_INPUT_NOT_RENDER_ACCEPTANCE");
            } else if (largeFont) {
                checkLargeFont(result);
                result.putString("privacy_large_font", "PASS_TOUCH_FULL_TEXT_RASTER_FINAL_LINE_BEFORE_PULSE");
            } else {
                characterize();
                result.putString("privacy_recreation", "PASS_FIRST_COLLAPSED_EXPANDED_RECREATED_COLLAPSED");
            }
            sendStatus(0, new Bundle(status));
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            String description = failure.toString();
            if (failure.getCause() != null) description += " <- " + failure.getCause();
            status.putString("stack", description);
            sendStatus(-2, status);
            result.putString(windowDiagnosis ? "privacy_focus_diagnosis" : largeFont ? "privacy_large_font" : "privacy_recreation", "FAIL");
            result.putString("reason", description);
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private Activity launchPlanner() {
        require(DEBUG_APP.equals(getTargetContext().getPackageName()), "Expected the isolated Wear debug app");
        PackageManager manager = getTargetContext().getPackageManager();
        require(manager.hasSystemFeature(PackageManager.FEATURE_WATCH), "Expected a Wear device");
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).setPackage(DEBUG_APP);
        var resolved = manager.resolveActivity(launcher, 0);
        require(resolved != null && resolved.activityInfo != null
            && ACTIVITY.equals(resolved.activityInfo.name), "Wear launcher did not resolve");
        require(DEBUG_APP.equals(resolved.activityInfo.packageName), "Launcher resolved outside debug app");
        // Like a launcher, start the component verified by the MAIN/LAUNCHER query.
        launcher.setComponent(new ComponentName(resolved.activityInfo.packageName, resolved.activityInfo.name));
        Activity first = startActivitySync(launcher);
        require(ACTIVITY.equals(first.getClass().getName()), "Wrong initial Activity");
        return first;
    }

    private void characterize() throws Exception {
        Activity first = launchPlanner();
        Application app = first.getApplication();
        CountDownLatch resumed = new CountDownLatch(1);
        AtomicReference<Activity> second = new AtomicReference<>();
        Application.ActivityLifecycleCallbacks observer = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity activity) {
                if (activity != first && ACTIVITY.equals(activity.getClass().getName())
                    && second.compareAndSet(null, activity)) {
                    resumed.countDown();
                }
            }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        };
        try {
            waitForIdleSync();
            onMain(() -> {
                Panel before = panel(first);
                before.expect(false);
                require(before.disclosure.performClick(), "Disclosure click was not handled");
                before.expect(true);
            });
            waitForIdleSync();
            onMain(() -> {
                Panel opened = panel(first);
                opened.expect(true);
                opened.scroll.scrollTo(0, opened.body.getTop());
                require(opened.scroll.getScrollY() > 0, "Opening did not create a scrollable reading position");
                app.registerActivityLifecycleCallbacks(observer);
                first.recreate();
            });
            require(resumed.await(15, TimeUnit.SECONDS), "A different Wear Activity never resumed");
            waitForIdleSync();
            onMain(() -> {
                Activity recreated = second.get();
                require(recreated != null && recreated != first, "Expected a new Activity");
                panel(recreated).expect(false);
            });
        } finally {
            onMain(() -> {
                app.unregisterActivityLifecycleCallbacks(observer);
                Activity recreated = second.get();
                if (recreated != null && !recreated.isDestroyed()) recreated.finish();
                if (!first.isDestroyed()) first.finish();
            });
        }
    }

    /** Observations only. This path does not send input or alter display/security state. */
    private void observeWindow(Bundle result) {
        Activity activity = launchPlanner();
        UiAutomation ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        require(ui != null, "UiAutomation not available to the disposable test runner");
        AccessibilityServiceInfo info = ui.getServiceInfo();
        require(info != null, "UiAutomation service info missing");
        int oldFlags = info.flags;
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        ui.setServiceInfo(info);
        try {
            var keyguard = activity.getSystemService(KeyguardManager.class);
            var power = activity.getSystemService(PowerManager.class);
            require(keyguard != null && power != null, "Platform diagnostic services are unavailable");
            for (int i = 0; i < 3; i++) {
                waitForIdleSync();
                AtomicReference<String> appState = new AtomicReference<>();
                onMain(() -> {
                    var config = activity.getResources().getConfiguration();
                    require(config.isScreenRound() && Math.abs(config.fontScale - 1.24f) < 0.001f,
                        "Expected round AVD and effective font scale 1.24, observed " + config.fontScale);
                    appState.set("appFocused=" + activity.hasWindowFocus()
                        + " appWindowVisibility=" + activity.getWindow().getDecorView().getWindowVisibility()
                        + " fontScale=" + config.fontScale);
                });
                AccessibilityNodeInfo active = ui.getRootInActiveWindow();
                StringBuilder windows = new StringBuilder();
                for (AccessibilityWindowInfo window : ui.getWindows()) {
                    if (!window.isActive() && !window.isFocused()) continue;
                    AccessibilityNodeInfo root = window.getRoot();
                    windows.append(" [type=").append(window.getType())
                        .append(" title=").append(metadata(window.getTitle()))
                        .append(" rootPackage=").append(metadata(root == null ? null : root.getPackageName()))
                        .append(" rootClass=").append(metadata(root == null ? null : root.getClassName()))
                        .append(" active=").append(window.isActive())
                        .append(" focused=").append(window.isFocused()).append(']');
                }
                result.putString("focus_sample_" + (i + 1), appState.get()
                    + " interactive=" + power.isInteractive()
                    + " keyguardLocked=" + keyguard.isKeyguardLocked()
                    + " deviceLocked=" + keyguard.isDeviceLocked()
                    + " deviceSecure=" + keyguard.isDeviceSecure()
                    + " activePackage=" + metadata(active == null ? null : active.getPackageName())
                    + " windows=" + windows);
                if (i == 2) {
                    result.putString("wm_focus_metadata", readWmFocus(ui));
                    result.putString("sysui_semantics", systemSemantics(active));
                }
                if (i < 2) SystemClock.sleep(1_500);
            }
        } finally {
            info.flags = oldFlags;
            ui.setServiceInfo(info);
            onMain(activity::finish);
        }
    }

    private static String readWmFocus(UiAutomation ui) {
        // Shell and APK run on the fresh synthetic emulator only. Never return the unfiltered dump.
        String cmd = "timeout 3s dumpsys window windows | grep -m 5 -E 'mCurrentFocus=|mFocusedApp=|mTopFocusedDisplayId='";
        try (ParcelFileDescriptor.AutoCloseInputStream input =
                 new ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd));
             BufferedReader reader = new BufferedReader(new InputStreamReader(input))) {
            ArrayList<String> lines = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                String line = reader.readLine();
                if (line == null) break;
                lines.add(metadata(line.trim()));
            }
            return lines.isEmpty() ? "NO_FOCUS_LINES" : String.join(" | ", lines);
        } catch (IOException e) {
            return "READ_ERROR_" + e.getClass().getSimpleName();
        }
    }

    private static String systemSemantics(AccessibilityNodeInfo root) {
        String sysui = "com.google.android.wearable.sysui";
        if (root == null || !TextUtils.equals(root.getPackageName(), sysui)) return "NO_SYSUI_ROOT";
        ArrayDeque<AccessibilityNodeInfo> pending = new ArrayDeque<>();
        ArrayList<String> landmarks = new ArrayList<>();
        pending.add(root);
        int visited = 0;
        while (!pending.isEmpty() && visited++ < 36 && landmarks.size() < 12) {
            AccessibilityNodeInfo node = pending.removeFirst();
            if (!TextUtils.equals(node.getPackageName(), sysui)) continue;
            CharSequence id = node.getViewIdResourceName();
            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            if (id != null || !TextUtils.isEmpty(text) || !TextUtils.isEmpty(desc)) {
                landmarks.add(metadata(node.getClassName()) + ":id=" + metadata(id)
                    + ":text=" + metadata(text) + ":desc=" + metadata(desc));
            }
            for (int i = 0; i < node.getChildCount() && pending.size() < 36; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) pending.addLast(child);
            }
        }
        return "visited=" + visited + " landmarks=" + landmarks;
    }

    private static String metadata(CharSequence input) {
        if (input == null) return "<none>";
        String clean = input.toString().replaceAll("\\p{Cntrl}", " ");
        return clean.substring(0, Math.min(120, clean.length()));
    }

    private void checkLargeFont(Bundle result) {
        Activity activity = launchPlanner();
        AtomicReference<Rect> tap = new AtomicReference<>();
        try {
            waitForIdleSync();
            onMain(() -> {
                var config = activity.getResources().getConfiguration();
                require(config.isScreenRound(), "Expected the round configuration");
                result.putString("effective_font_scale", Float.toString(config.fontScale));
                require(Math.abs(config.fontScale - expectedFontScale) < 0.001f,
                    "Expected effective fontScale=" + expectedFontScale + " but was " + config.fontScale);
                Panel p = panel(activity);
                p.expect(false);
                p.scroll.scrollTo(0, p.disclosure.getTop() + p.disclosure.getHeight()/2 - p.scroll.getHeight()/2);
                Rect bounds = new Rect();
                require(p.disclosure.getGlobalVisibleRect(bounds) && !bounds.isEmpty(), "Disclosure not reachable");
                require(insideRoundDisplay(p.scroll, bounds.centerX(), bounds.centerY()), "Tap outside round face");
                tap.set(bounds);
                result.putString("disclosure_visible_bounds", bounds.toShortString());
            });
            Rect bounds = tap.get();
            UiAutomation ui = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            require(ui != null, "UiAutomation not available to the disposable test runner");
            awaitSafeTapTarget(ui, activity, bounds, result);
            long time = SystemClock.uptimeMillis();
            sendTapPoint(time, MotionEvent.ACTION_DOWN, bounds);
            sendTapPoint(time, MotionEvent.ACTION_UP, bounds);
            result.putString("input_dispatch", "TOUCHSCREEN_DOWN_UP_ACCEPTED");
            waitForIdleSync();
            onMain(() -> {
                Panel p = panel(activity);
                p.expect(true); // Only the disclosure gets a physical touch event on the emulator.
                ViewGroup stack = (ViewGroup) p.body.getParent();
                Button pulse = null;
                for (int i=0; i<stack.getChildCount(); i++) {
                    View child = stack.getChildAt(i);
                    if (child instanceof Button && TextUtils.equals(((Button)child).getText(), value(activity,"read_pulse"))) {
                        require(pulse == null, "Duplicate pulse control");
                        pulse = (Button) child;
                    }
                }
                require(pulse != null && stack.indexOfChild(p.disclosure) < stack.indexOfChild(p.body)
                    && stack.indexOfChild(p.body) < stack.indexOfChild(pulse)
                    && p.body.getBottom() <= pulse.getTop(), "Disclosure is not entirely before the pulse control");
                Layout text = p.body.getLayout();
                require(text != null && text.getLineCount() > 0 && p.body.getWidth() > 0 && p.body.getHeight() > 0,
                    "No laid-out privacy text");
                int last = text.getLineCount()-1;
                require(text.getLineStart(0)==0 && text.getLineEnd(last)==p.body.length(), "Incomplete text layout");
                require(text.getHeight() + p.body.getTotalPaddingTop() + p.body.getTotalPaddingBottom()
                    <= p.body.getHeight(), "Text clipped vertically");
                for (int i=0; i<=last; i++) {
                    require(text.getEllipsisCount(i)==0 && text.getLineRight(i) <= text.getWidth()+1
                        && text.getLineLeft(i) >= -1, "Text clipped/ellipsized on line " + i);
                }
                result.putString("raster_glyph_lines", Integer.toString(assertGlyphRows(p.body, text)));
                result.putString("body_text_lines", Integer.toString(text.getLineCount()));
                int y = p.body.getTop() + p.body.getTotalPaddingTop() + (text.getLineTop(last)+text.getLineBottom(last))/2;
                p.scroll.scrollTo(0, y-p.scroll.getHeight()/2);
                int[] bodyXY = new int[2];
                p.body.getLocationOnScreen(bodyXY);
                int lineY = bodyXY[1] + p.body.getTotalPaddingTop() + (text.getLineTop(last)+text.getLineBottom(last))/2;
                int left = bodyXY[0] + p.body.getTotalPaddingLeft() + (int)Math.floor(text.getLineLeft(last));
                int right = bodyXY[0] + p.body.getTotalPaddingLeft() + (int)Math.ceil(text.getLineRight(last));
                Rect visible = new Rect();
                require(right>left && p.body.getGlobalVisibleRect(visible)
                    && visible.contains(left, lineY) && visible.contains(right-1,lineY)
                    && insideRoundDisplay(p.scroll,left,lineY) && insideRoundDisplay(p.scroll,right-1,lineY),
                    "Final text line not reachable inside round viewport");
                result.putString("final_line_visible_bounds", visible.toShortString());
            });
        } finally {
            onMain(activity::finish);
        }
    }

    private void awaitSafeTapTarget(UiAutomation ui, Activity activity, Rect expected,
                                    Bundle result) {
        long start = SystemClock.elapsedRealtime();
        long budgetMillis = expectedFontScale > 1f ? 100_000 : 8_000;
        boolean focused = false;
        int systemSamples = 0;
        int ownSafeSamples = 0;
        String active = "<no active root>";
        PowerManager power = activity.getSystemService(PowerManager.class);
        KeyguardManager keyguard = activity.getSystemService(KeyguardManager.class);
        require(power != null && keyguard != null, "Platform diagnostic services are unavailable");
        do {
            AccessibilityNodeInfo root = ui.getRootInActiveWindow();
            CharSequence name = root == null ? null : root.getPackageName();
            active = name == null ? "<no active root>" : name.toString();
            if ("com.google.android.wearable.sysui".equals(active)) systemSamples++;
            AtomicReference<Boolean> guarded = new AtomicReference<>(false);
            onMain(() -> {
                Panel p = panel(activity);
                Rect now = new Rect();
                guarded.set(activity.hasWindowFocus()
                    && p.disclosure.getGlobalVisibleRect(now)
                    && now.contains(expected.centerX(), expected.centerY())
                    && insideRoundDisplay(p.scroll, expected.centerX(), expected.centerY()));
            });
            focused = guarded.get();
            // The startup overlay can no longer own input only if the active root is the
            // debug app AND the Activity actually has focus; lack of a root is not readiness.
            boolean owned = DEBUG_APP.equals(active) && focused && power.isInteractive()
                && !keyguard.isKeyguardLocked() && !keyguard.isDeviceLocked();
            ownSafeSamples = owned ? ownSafeSamples + 1 : 0;
            long elapsed = SystemClock.elapsedRealtime() - start;
            if (ownSafeSamples >= 2 && elapsed < budgetMillis) {
                result.putString("input_target", "DEBUG_APP_ACTIVE_FOCUSED_AND_BUTTON_REACHABLE");
                result.putString("startup_readiness", "READY sysuiSamples=" + systemSamples
                    + " active=" + active + " waitMillis=" + elapsed);
                return;
            }
            SystemClock.sleep(350);
        } while (SystemClock.elapsedRealtime() - start < budgetMillis);
        result.putString("input_target", "NOT_READY active=" + active + " focusedAndReachable=" + focused);
        result.putString("startup_readiness", "TIMEOUT sysuiSamples=" + systemSamples
            + " active=" + active + " interactive=" + power.isInteractive()
            + " keyguardLocked=" + keyguard.isKeyguardLocked()
            + " waitMillis=" + (SystemClock.elapsedRealtime() - start));
        throw new AssertionError("Debug planner never became the focused, reachable active input target");
    }

    private void sendTapPoint(long down, int action, Rect bounds) {
        MotionEvent motion = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, bounds.centerX(),
            bounds.centerY(), 0);
        motion.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try {
            // Instrumentation restricts the input target to the debug app UID. A race
            // back to a system window must fail rather than deliver foreign input.
            sendPointerSync(motion);
        } finally {
            motion.recycle();
        }
    }

    private static boolean insideRoundDisplay(ScrollView scroll, int x, int y) {
        // App fills this circular virtual display; panel may scroll, viewport never does.
        int[] xy = new int[2];
        scroll.getLocationOnScreen(xy);
        float dx = x - (xy[0] + scroll.getWidth()/2f);
        float dy = y - (xy[1] + scroll.getHeight()/2f);
        float radius = Math.min(scroll.getWidth(), scroll.getHeight())/2f;
        return dx*dx + dy*dy < radius*radius;
    }

    private static int assertGlyphRows(TextView body, Layout text) {
        int w=body.getWidth(), h=body.getHeight();
        require((long)w*h <= 4_000_000L, "Policy bitmap unexpectedly large");
        Bitmap shown=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Bitmap negative=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        ColorStateList original=body.getTextColors();
        try {
            body.draw(new Canvas(shown));
            body.setTextColor(Color.TRANSPARENT);
            body.draw(new Canvas(negative));
            int seen=0;
            int[] a=new int[w], b=new int[w];
            for (int line=0; line<text.getLineCount(); line++) {
                if (body.getText().subSequence(text.getLineStart(line),text.getLineEnd(line)).toString().isBlank()) continue;
                boolean glyph=false;
                int start=body.getTotalPaddingTop()+text.getLineTop(line);
                int end=body.getTotalPaddingTop()+text.getLineBottom(line);
                for (int row=start; row<end && !glyph; row++) {
                    shown.getPixels(a,0,w,0,row,w,1);
                    negative.getPixels(b,0,w,0,row,w,1);
                    for (int x=0; x<w; x++) if (a[x]!=b[x]) { glyph=true; break; }
                }
                require(glyph, "No rendered glyph pixels on nonblank line " + line);
                seen++;
            }
            require(seen>0, "Blank glyph raster");
            return seen;
        } finally {
            body.setTextColor(original);
            shown.recycle();
            negative.recycle();
        }
    }

    private Panel panel(Activity activity) {
        ViewGroup content = activity.findViewById(android.R.id.content);
        require(content != null && content.getChildCount() == 1
            && content.getChildAt(0) instanceof ScrollView, "Wrong Wear planner content");
        ScrollView scroll = (ScrollView) content.getChildAt(0);
        require(scroll.getChildCount() == 1 && scroll.getChildAt(0) instanceof ViewGroup,
            "Wrong planner hierarchy");
        ViewGroup list = (ViewGroup) scroll.getChildAt(0);
        Button disclosure = null;
        TextView body = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof Button && TextUtils.equals(child.getContentDescription(),
                value(activity, "pulse_privacy_title"))) {
                require(disclosure == null, "Privacy disclosure is ambiguous");
                disclosure = (Button) child;
            }
            if (child instanceof TextView && TextUtils.equals(((TextView) child).getText(),
                value(activity, "pulse_privacy_policy"))) {
                require(body == null, "Privacy body is ambiguous");
                body = (TextView) child;
            }
        }
        require(disclosure != null && body != null, "Offline privacy panel is missing");
        return new Panel(activity, scroll, disclosure, body);
    }

    private static CharSequence value(Activity activity, String key) {
        int id = activity.getResources().getIdentifier(key, "string", activity.getPackageName());
        require(id != 0, "Missing target resource: " + key);
        return activity.getText(id);
    }

    private record Panel(Activity activity, ScrollView scroll, Button disclosure, TextView body) {
        void expect(boolean expanded) {
            require(body.getVisibility() == (expanded ? View.VISIBLE : View.GONE),
                expanded ? "Policy stayed hidden" : "Policy was not collapsed");
            require(TextUtils.equals(disclosure.getStateDescription(), value(activity,
                expanded ? "pulse_privacy_expanded" : "pulse_privacy_collapsed")),
                "Disclosure state description disagrees with visibility");
        }
    }

    /** Assert on the UI thread without turning a failed assertion into an app-process crash. */
    private void onMain(Runnable operation) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try { operation.run(); } catch (Throwable error) { failure.set(error); }
        });
        if (failure.get() != null) throw new AssertionError("Main thread assertion failed", failure.get());
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
