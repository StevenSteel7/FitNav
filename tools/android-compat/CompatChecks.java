package dev.fitnav.bridge;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.*;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.*;
import java.io.*;
import java.lang.ref.WeakReference;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Real permission and projection UI, with an emulator-only Maps notification fixture. */
public final class CompatChecks extends Instrumentation {
    private UiAutomation ui;
    private Context context;
    private SharedPreferences prefs;
    private volatile MainActivity main;
    private final List<String> passed = new ArrayList<>();
    private String stage = "startup";

    public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }
    @Override public void callActivityOnResume(Activity activity) {
        super.callActivityOnResume(activity);
        if (activity instanceof MainActivity) main = (MainActivity)activity;
    }
    private void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private void pause(long millis) { SystemClock.sleep(millis); }
    private void until(Callable<Boolean> condition, String message) throws Exception {
        long deadline = SystemClock.uptimeMillis() + 20000;
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition.call()) return;
            pause(150);
        }
        throw new AssertionError(message + "\nUI: " + describe(ui.getRootInActiveWindow()));
    }
    private void report(String text) {
        stage = text;
        Bundle output = new Bundle(); output.putString("stream", text + "\n"); sendStatus(0, output);
    }
    private void pass(String text) { passed.add(text); report("PASS: " + text); }
    private void screenshot(String name) {
        try {
            Bitmap bitmap = ui.takeScreenshot(); if (bitmap == null) return;
            File dir = new File(context.getExternalFilesDir(null), "compat"); dir.mkdirs();
            try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            bitmap.recycle();
        } catch (Exception ignored) { }
    }
    private String describe(AccessibilityNodeInfo node) {
        if (node == null) return "<no root>";
        StringBuilder text = new StringBuilder();
        if (node.getText() != null) text.append(node.getText()).append(" | ");
        if (node.getContentDescription() != null) text.append('[').append(node.getContentDescription()).append("] ");
        for (int i=0;i<node.getChildCount();i++) text.append(describe(node.getChild(i)));
        return text.toString();
    }
    private AccessibilityNodeInfo find(AccessibilityNodeInfo node, String label) {
        if (node == null) return null;
        if (label.contentEquals(node.getText() == null ? "" : node.getText())
                || label.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription())) return node;
        for (int i=0;i<node.getChildCount();i++) {
            AccessibilityNodeInfo found = find(node.getChild(i), label); if (found != null) return found;
        }
        return null;
    }
    private boolean clickNode(AccessibilityNodeInfo node) {
        if (node == null) return false;
        node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
        pause(120); node.refresh();
        for (int depth=0; node != null && depth<5; depth++,node=node.getParent()) {
            if (node.isClickable() && node.isEnabled()) {
                AccessibilityNodeInfo before=ui.getRootInActiveWindow();
                int window=before==null?-1:before.getWindowId();
                String previous=describe(before);
                boolean checked=node.isChecked();
                boolean acknowledged=node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                pause(350);
                AccessibilityNodeInfo after=ui.getRootInActiveWindow();
                // A dismissed dialog may lose its acknowledgement; a stale node must be retried.
                if(acknowledged || (after!=null && after.getWindowId()!=window)
                        || !previous.equals(describe(after))) return true;
                if(node.refresh() && node.isChecked()!=checked)return true;
                return false;
            }
        }
        return false;
    }
    private boolean scroll(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isScrollable() && node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true;
        for (int i=0;i<node.getChildCount();i++) if (scroll(node.getChild(i))) return true;
        return false;
    }
    private AccessibilityNodeInfo checkable(AccessibilityNodeInfo node) {
        if(node==null)return null;
        if(node.isCheckable() && node.isEnabled())return node;
        for(int i=0;i<node.getChildCount();i++) {
            AccessibilityNodeInfo found=checkable(node.getChild(i));if(found!=null)return found;
        }
        return null;
    }
    private void toggle(String label) throws Exception {
        report("UI toggle: "+label);
        until(()->{
            AccessibilityNodeInfo node=find(ui.getRootInActiveWindow(),label);
            for(int i=0;node!=null && i<5;i++,node=node.getParent()) {
                AccessibilityNodeInfo control=checkable(node);
                if(control!=null) {
                    control.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
                    pause(150);control.refresh();
                    Rect bounds=new Rect();control.getBoundsInScreen(bounds);
                    if(bounds.isEmpty())return false;
                    long now=SystemClock.uptimeMillis();
                    MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,bounds.exactCenterX(),bounds.exactCenterY(),0);
                    down.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(down,true);down.recycle();
                    pause(70);
                    MotionEvent up=MotionEvent.obtain(now,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,bounds.exactCenterX(),bounds.exactCenterY(),0);
                    up.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(up,true);up.recycle();
                    pause(350);return true;
                }
            }
            return false;
        },"Cannot toggle "+label);
    }
    private void click(String label) throws Exception {
        report("UI action: " + label);
        for (int i=0;i<16;i++) {
            if (clickMainView(label)) { pause(350); return; }
            AccessibilityNodeInfo root = ui.getRootInActiveWindow();
            AccessibilityNodeInfo node = find(root,label);
            if (clickNode(node)) return;
            scroll(root); pause(200);
        }
        throw new AssertionError("Cannot click " + label + ": " + describe(ui.getRootInActiveWindow()));
    }
    private View appView(View view, String label) {
        if (!view.isShown()) return null;
        if (view.isClickable() && view.isEnabled()
                && ((view instanceof TextView && label.contentEquals(((TextView)view).getText()))
                    || label.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) {
                View found=appView(group.getChildAt(i),label);if(found!=null)return found;
            }
        }
        return null;
    }
    private boolean clickMainView(String label) {
        boolean[] clicked={false};
        runOnMainSync(()->{
            if (main==null || main.isDestroyed()) return;
            View root=null;
            if(main.hasWindowFocus())root=main.getWindow().getDecorView();
            else try {
                Field field=MainActivity.class.getDeclaredField("notificationAccessDialog");
                field.setAccessible(true);Dialog dialog=(Dialog)field.get(main);
                if(dialog!=null && dialog.isShowing())root=dialog.getWindow().getDecorView();
            } catch(Exception error) { throw new RuntimeException(error); }
            if(root==null)return;
            View view=appView(root,label);
            if(view!=null)clicked[0]=view.performClick();
        });
        return clicked[0];
    }
    private void clickAny(String... labels) throws Exception {
        report("UI action: " + Arrays.toString(labels));
        until(() -> { AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            for(String label:labels) if(clickNode(find(root,label)))return true;
            return false;
        }, "Cannot find action " + Arrays.toString(labels));
    }
    private void key(int code) {
        long t=SystemClock.uptimeMillis();
        ui.injectInputEvent(new KeyEvent(t,t,KeyEvent.ACTION_DOWN,code,0),true);
        ui.injectInputEvent(new KeyEvent(t,t+30,KeyEvent.ACTION_UP,code,0),true); pause(300);
    }
    private void backToMain() throws Exception {
        for (int i=0;i<7;i++) {
            if (mainFocused()) { waitForIdleSync(); return; }
            ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            // First-use Settings can stall while Play services initializes. Never queue
            // another Back while the previous transition may still be in flight.
            long deadline = SystemClock.uptimeMillis()+20000;
            while (SystemClock.uptimeMillis()<deadline) {
                if (mainFocused()) { waitForIdleSync(); return; }
                pause(150);
            }
        }
        throw new AssertionError("Could not return from Settings: " + describe(ui.getRootInActiveWindow()));
    }
    private boolean mainFocused() {
        boolean[] focused={false};
        runOnMainSync(()->focused[0]=main!=null && !main.isDestroyed() && main.hasWindowFocus());
        return focused[0];
    }
    private boolean granted(String permission) { return context.checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED; }
    private boolean access() { return context.getSystemService(NotificationManager.class)
            .isNotificationListenerAccessGranted(new ComponentName(context,BridgeNotificationListener.class)); }
    private Button action(View view, String label) {
        if(view instanceof Button && label.contentEquals(((Button)view).getText()))return (Button)view;
        if(view instanceof ViewGroup) { ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) { Button found=action(group.getChildAt(i),label);if(found!=null)return found; }
        } return null;
    }
    private boolean startEnabled() {
        boolean[] result={false}; runOnMainSync(()->{
            Button button=action(main.getWindow().getDecorView(),"Start navigation");
            result[0]=button!=null && button.isEnabled();
        });return result[0];
    }
    private BridgeNotificationListener mapsCallback;
    private StatusBarNotification routeFixture;
    private void fixture(boolean active) throws Exception {
        if (mapsCallback == null) {
            mapsCallback = new BridgeNotificationListener();
            Method attach = ContextWrapper.class.getDeclaredMethod("attachBaseContext", Context.class);
            attach.setAccessible(true); attach.invoke(mapsCallback, context);
            Notification source = new Notification.Builder(context, "fixture")
                    .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                    .setContentTitle("200 m · Turn left onto Emulator Road")
                    .setContentText("Arrive 12:30 · 10 min · 2 km")
                    .setCategory("navigation").setOngoing(true).build();
            routeFixture = new StatusBarNotification("com.google.android.apps.maps",
                    "com.google.android.apps.maps", 3101, "fixture", android.os.Process.myUid(),
                    android.os.Process.myPid(), 0, source, android.os.Process.myUserHandle(),
                    System.currentTimeMillis());
        }
        if (active) mapsCallback.onNotificationPosted(routeFixture);
        else mapsCallback.onNotificationRemoved(routeFixture);
    }
    private StatusBarNotification[] ownNotifications() { return context.getSystemService(NotificationManager.class).getActiveNotifications(); }
    private Notification notification(int id) {
        for(StatusBarNotification n:ownNotifications())if(n.getId()==id)return n.getNotification();return null;
    }
    private void settingsChecks() throws Exception {
        click("Fit Nav settings"); click("Every 5 seconds"); screenshot("settings");click("Save");
        until(()->prefs.getInt(MapUpdateRate.PREF_SECONDS,0)==5,"Settings Save failed");
        until(()->mainFocused(),"Settings Save did not return to Main");waitForIdleSync();pause(400);
        click("Fit Nav settings"); click("Every 3 seconds");click("Back");
        until(()->mainFocused(),"Settings Back did not return to Main");waitForIdleSync();pause(400);
        check(prefs.getInt(MapUpdateRate.PREF_SECONDS,0)==5,"Back saved an unwanted settings change");
        pass("settings Save and Back");
    }
    private void beginCapture(boolean fromNotification) throws Exception {
        if(fromNotification) {
            until(()->notification(3906)!=null,"Missing Fit Nav Maps shortcut");
            Notification n=notification(3906);
            check("Fit Nav Maps".contentEquals(n.extras.getCharSequence(Notification.EXTRA_TITLE)),"Wrong trip alert");
            check(ownNotifications().length==1,"Unexpected duplicate direction/capture alerts");
            n.contentIntent.send();
        } else {
            // The fixture is not in Android's notification store; replay it after any listener rebind.
            fixture(true);until(()->startEnabled(),"Start did not unlock for the replayed Maps route");
            Field pending=MainActivity.class.getDeclaredField("waitingForScreenConsent");pending.setAccessible(true);
            report("Restart state: route="+BridgeNotificationListener.isNavigationDetected()
                    +", pendingConsent="+pending.getBoolean(main)+", running="+prefs.getBoolean("mirror_running",false));
            click("Start navigation");
        }
        clickAny("Start now","Start recording","Share screen","Start","Share");
        until(()->prefs.getBoolean("mirror_running",false),"Screen capture did not start");
        until(()->notification(3904)!=null,"Foreground capture notification missing");
        until(()->prefs.getString("mirror_status","").contains("Waiting: show"),"Projection did not deliver screen frames");
        check(notification(3906)==null,"Trip alert remained beside active capture");
        boolean locked=prefs.getBoolean(CaptureTouchLockService.PREF_ENABLED,false);
        if(locked)until(()->CaptureTouchLockService.isConnected(),"Touch-lock service disconnected during capture");
        Field connection=CaptureTouchLockService.class.getDeclaredField("connection");connection.setAccessible(true);
        Object service=((WeakReference<?>)connection.get(null)).get();
        Field shield=CaptureTouchLockService.class.getDeclaredField("shield");shield.setAccessible(true);
        if(locked)until(()->shield.get(service)!=null || find(ui.getRootInActiveWindow(),"Got it")!=null,
                "Touch-lock overlay was not attached and no system fullscreen hint was shown");
        pause(1800);
        AccessibilityNodeInfo hint=find(ui.getRootInActiveWindow(),"Got it");
        if(hint!=null) {
            Rect bounds=new Rect();hint.getBoundsInScreen(bounds);
            long time=SystemClock.uptimeMillis();
            MotionEvent down=MotionEvent.obtain(time,time,MotionEvent.ACTION_DOWN,bounds.exactCenterX(),bounds.exactCenterY(),0);
            down.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(down,true);down.recycle();
            pause(70);
            MotionEvent up=MotionEvent.obtain(time,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,bounds.exactCenterX(),bounds.exactCenterY(),0);
            up.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(up,true);up.recycle();
            until(()->find(ui.getRootInActiveWindow(),"Got it")==null,"System fullscreen hint cannot be dismissed with touch lock enabled");
            report("System fullscreen hint dismissed by a normal touch");
            if(locked)until(()->shield.get(service)!=null,"Touch lock did not resume after fullscreen hint");
        }
        if(locked)until(()->shield.get(service)!=null,"Touch-lock overlay did not attach after system UI settled");
        else check(service==null || shield.get(service)==null,"Disabled touch lock still attached an overlay");
        screenshot(fromNotification?"capture-from-notification":"capture-restart");
    }
    private void stopCapture() throws Exception {
        key(KeyEvent.KEYCODE_VOLUME_UP);
        until(()->!prefs.getBoolean("mirror_running",true),"Volume Up did not stop capture");
        until(()->notification(3904)==null,"Capture notification remained after stopping");
        backToMain();
    }
    private void retiredWorkerCheck() throws Exception {
        MirrorSender previous=new MirrorSender(context);
        Field field=MirrorSender.class.getDeclaredField("worker");field.setAccessible(true);
        ExecutorService worker=(ExecutorService)field.get(previous);
        CountDownLatch queued=new CountDownLatch(1), release=new CountDownLatch(1);
        worker.execute(()->{queued.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});
        check(queued.await(5,TimeUnit.SECONDS),"Transfer worker did not start");
        try {
            previous.stop("previous session stopped");
            prefs.edit().putBoolean("mirror_running",true).putString("mirror_status","new session active").commit();
        } finally { release.countDown(); }
        check(worker.awaitTermination(10,TimeUnit.SECONDS),"Retired worker did not finish");
        check(prefs.getBoolean("mirror_running",false),"Old worker stopped the new capture session");
        check("new session active".equals(prefs.getString("mirror_status","")),"Old worker replaced the new capture status");
        prefs.edit().putBoolean("mirror_running",false).putString("mirror_status","Minimap capture stopped").commit();
        pass("retired transfer worker cannot overwrite a newer capture session");
    }
    public void onStart() {
        Bundle result=new Bundle();
        try {
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityServiceInfo automation=ui.getServiceInfo();
            automation.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            ui.setServiceInfo(automation);
            context=getTargetContext();prefs=context.getSharedPreferences("bridge",0);
            main=(MainActivity)startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            report("Android "+Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT);
            screenshot("first-launch");click("Not now");waitForIdleSync();
            check(!prefs.getBoolean(CaptureTouchLockService.PREF_ENABLED,false),"Touch lock should default off");
            runOnMainSync(()->{
                Button option=action(main.getWindow().getDecorView(),"Touch lock during capture (optional)");
                check(option instanceof CheckBox && !((CheckBox)option).isChecked(),"Optional touch-lock checkbox should default unchecked");
            });
            check(!startEnabled(),"Fresh Start was enabled");
            click("Enable notification access");click("Open settings");toggle("Allow notification access");
            clickAny("Allow","OK");until(()->access(),"Notification access not granted through Settings");backToMain();
            until(()->prefs.getBoolean("listener_connected",false),"Android did not bind notification listener");
            pass("first launch; notification access Settings and service binding");

            click("Allow Nearby devices");
            report("Nearby request dispatched="+prefs.getBoolean("bluetooth_requested",false));
            screenshot("nearby-permission");clickAny("Don’t allow","Don't allow","Deny");
            until(()->mainFocused() && !granted(Manifest.permission.BLUETOOTH_CONNECT),"Nearby denial failed / dialog remained open");
            click("Allow Nearby devices");clickAny("Allow");until(()->granted(Manifest.permission.BLUETOOTH_CONNECT),"Nearby permission not granted");
            pass("Nearby devices denial, retry and grant");
            if(Build.VERSION.SDK_INT>=33) {
                click("Allow notifications");screenshot("notification-permission");clickAny("Don’t allow","Don't allow","Deny");
                until(()->mainFocused(),"Notification denial did not close its dialog");
                click("Allow notifications");clickAny("Allow");
                until(()->granted(Manifest.permission.POST_NOTIFICATIONS),"Notification permission not granted");
                pass("notification permission denial, retry and grant");
            } else {
                check(context.getSystemService(NotificationManager.class).areNotificationsEnabled(),"Android 12 notifications disabled");
                check(find(ui.getRootInActiveWindow(),"Allow notifications")==null,"Android 12 incorrectly requests Android 13 notification permission");
                pass("Android 12 notifications work without a runtime notification prompt");
            }
            check(!startEnabled(),"Permissions unlocked Start without Maps navigation");
            fixture(true);until(()->BridgeNotificationListener.isNavigationDetected() && startEnabled(),"Live Maps notification did not unlock Start");
            until(()->prefs.getString("maps_bridge_instruction","").contains("Emulator Road"),"Maps directions were not parsed");
            pass("Maps callback route detection, directions parsing and Start readiness");

            report("Touch-lock setup: access="+CaptureTouchLockService.hasAccessibilityAccess(context)
                    +", requested="+prefs.getBoolean(CaptureTouchLockService.PREF_ENABLED,false));
            click("Touch lock during capture (optional)");click("Open Accessibility settings");
            until(()->{ AccessibilityNodeInfo root=ui.getRootInActiveWindow();
                return root!=null && "com.android.settings".contentEquals(root.getPackageName());
            },"Accessibility Settings did not open");
            backToMain();
            until(()->startEnabled(),"Declining optional touch-lock access blocked navigation");
            click("Enable touch lock access");click("Open Accessibility settings");
            until(()->{
                AccessibilityNodeInfo root=ui.getRootInActiveWindow();
                if(find(root,"Fit Nav touch lock")!=null)return true;
                for(String label:new String[]{"Downloaded apps","Installed apps","Downloaded services"}) {
                    if(clickNode(find(root,label)))break;
                }
                return false;
            },"Fit Nav touch lock not listed in Accessibility Settings");
            click("Fit Nav touch lock");toggle("Use Fit Nav touch lock");
            if(!CaptureTouchLockService.hasAccessibilityAccess(context))clickAny("Allow","OK");
            until(()->CaptureTouchLockService.hasAccessibilityAccess(context),"Touch lock permission not granted");backToMain();
            until(()->CaptureTouchLockService.isConnected() && startEnabled(),"Touch lock did not bind / Start did not unlock");
            pass("optional touch-lock permission denial, Settings retry and accessibility binding");

            click("Touch lock during capture (optional)");
            check(!prefs.getBoolean(CaptureTouchLockService.PREF_ENABLED,true) && startEnabled(),
                    "Disabling optional touch lock should keep navigation ready");
            pass("touch lock defaults off; declined access and disabling never block Start");

            fixture(false);until(()->!BridgeNotificationListener.isNavigationDetected()&&!startEnabled(),"Ended route did not disable Start");
            fixture(true);until(()->startEnabled(),"New Maps route did not unlock Start");screenshot("navigation-ready");
            pass("navigation ending and restarting updates Start immediately");
            settingsChecks();
            Notification trip=notification(3906);check(trip!=null,"Trip shortcut missing");trip.contentIntent.send();
            clickAny("Cancel");until(()->startEnabled(),"Declining capture left Start disabled");
            pass("screen-sharing consent cancellation and retry");
            fixture(false);pause(300);fixture(true);until(()->startEnabled(),"Route fixture restart failed");
            beginCapture(true);pass("notification shortcut -> real screen sharing and frames with optional touch lock disabled");
            stopCapture();pass("Volume Up stops capture, restores the app and removes capture notification");
            click("Touch lock during capture (optional)");
            check(prefs.getBoolean(CaptureTouchLockService.PREF_ENABLED,false),"Touch-lock opt-in was not saved");
            beginCapture(false);stopCapture();pass("fresh screen-sharing consent and capture restart");
            fixture(false);until(()->!startEnabled(),"Final stopped navigation left Start enabled");
            retiredWorkerCheck();
            FitNavColors colors=FitNavColors.from(context);
            check(colors.primary==context.getColor(android.R.color.system_accent1_200),"Dynamic palette failed");
            pass("Material You palette on this Android version");
            result.putString("compat_success","true");
        } catch(Throwable error) {
            screenshot("failure");result.putString("compat_success","false");
            result.putString("failure_stage",stage);result.putString("stream",android.util.Log.getStackTraceString(error));
            try {
                Field pending=MainActivity.class.getDeclaredField("waitingForScreenConsent");pending.setAccessible(true);
                result.putString("capture_state","route="+BridgeNotificationListener.isNavigationDetected()
                        +", pendingConsent="+pending.getBoolean(main)+", running="+prefs.getBoolean("mirror_running",false)
                        +", listener="+prefs.getBoolean("listener_connected",false));
            } catch(Exception ignored) { }
        }
        result.putInt("api",Build.VERSION.SDK_INT);result.putStringArrayList("checks",new ArrayList<>(passed));
        finish("true".equals(result.getString("compat_success"))?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
}
