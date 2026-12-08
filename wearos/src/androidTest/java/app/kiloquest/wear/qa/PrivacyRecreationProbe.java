package app.kiloquest.wear.qa;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Test-only characterization, not the desired UX or a TalkBack focus test. */
public final class PrivacyRecreationProbe extends Instrumentation {
    private static final String ACTIVITY = "app.kiloquest.wear.WearActivity";
    private static final String DEBUG_APP = "cloud.kluth.kiloquest.wear.debug";

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle status = new Bundle();
        status.putString("class", PrivacyRecreationProbe.class.getName());
        status.putString("test", "characterizesOfflineDisclosureRecreation");
        status.putInt("numtests", 1);
        status.putInt("current", 1);
        sendStatus(1, new Bundle(status));
        Bundle result = new Bundle();
        try {
            characterize();
            sendStatus(0, new Bundle(status));
            result.putString("privacy_recreation", "PASS_FIRST_COLLAPSED_EXPANDED_RECREATED_COLLAPSED");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            String description = failure.getCause() == null ? failure.toString() : failure.getCause().toString();
            status.putString("stack", description);
            sendStatus(-2, status);
            result.putString("privacy_recreation", "FAIL");
            result.putString("reason", description);
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void characterize() throws Exception {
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
