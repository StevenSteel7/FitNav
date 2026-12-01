package dev.fitnav.bridge;

import android.app.Instrumentation;
import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** Exercises the actual Android VectorDrawable renderer, without Bluetooth or permissions. */
public final class IconMetadataChecks extends Instrumentation {
    public void onCreate(Bundle arguments) { super.onCreate(arguments);start(); }
    public void onStart() {
        Bundle result=new Bundle();
        try {
            String metadata=F3aInstaller.iconMetadata(getTargetContext());
            if(!metadata.matches("fitnav;FFFFFF;0FA3A0;Fit Nav;Fit Nav;[0-9A-F]{256}"))
                throw new AssertionError("Invalid rendered logo metadata: "+metadata);
            String bits=metadata.substring(metadata.lastIndexOf(';')+1);
            if(bits.matches("0+") || bits.matches("F+"))throw new AssertionError("Rendered arrow is missing");
            byte[] index=F3aInstaller.updateF3aIndex("fitnav;B0D4F8;305AAC;Fit Nav;Fit Nav\n".getBytes(StandardCharsets.ISO_8859_1),metadata);
            if(!new String(index,StandardCharsets.ISO_8859_1).equals(metadata+"\n"))throw new AssertionError("Old icon was not updated");
            File file=new File(getTargetContext().getExternalFilesDir(null),"fitnav.meta");
            try(FileOutputStream output=new FileOutputStream(file)){output.write((metadata+"\n").getBytes(StandardCharsets.ISO_8859_1));}
            if(getTargetContext().checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED)
                throw new AssertionError("Sender permission test requires a fresh install without Nearby devices access");
            SharedPreferences prefs=getTargetContext().getSharedPreferences("bridge",0);
            prefs.edit().putBoolean("native_enabled",false).remove(NativeNavSender.PREF_STATUS).commit();
            NativeNavSender.queueCodeBridge(getTargetContext(),true,"200 m","Turn left","Google Maps");
            awaitPermissionStatus(prefs);
            prefs.edit().remove(NativeNavSender.PREF_STATUS).commit();
            NativeNavSender.queueCodeBridge(getTargetContext(),false,"","","");
            awaitPermissionStatus(prefs);
            result.putString("success","true");result.putString("stream","PASS: Android rendered logo metadata; legacy entry upgraded; automatic route and route-end sending ignore the old disabled flag and respect Bluetooth permission\n");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable error){result.putString("success","false");result.putString("stream",android.util.Log.getStackTraceString(error));finish(Activity.RESULT_CANCELED,result);}
    }
    private void awaitPermissionStatus(SharedPreferences prefs) {
        long deadline=SystemClock.elapsedRealtime()+10000;
        while(SystemClock.elapsedRealtime()<deadline) {
            if("Bluetooth permission is required".equals(prefs.getString(NativeNavSender.PREF_STATUS,"")))return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Automatic sender did not run / did not respect missing Bluetooth permission");
    }
}
