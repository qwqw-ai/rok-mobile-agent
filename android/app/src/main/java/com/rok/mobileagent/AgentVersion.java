package com.rok.mobileagent;

import android.content.Context;
import android.content.pm.PackageManager;

/** Always display the installed APK's actual version, never a hard-coded label. */
public final class AgentVersion {
    private AgentVersion() {}
    public static String get(Context context) {
        try {
            String version=context.getPackageManager()
                    .getPackageInfo(context.getPackageName(),0).versionName;
            return version==null || version.isEmpty() ? "?" : version;
        } catch (PackageManager.NameNotFoundException ignored) {
            return "?";
        }
    }
}
