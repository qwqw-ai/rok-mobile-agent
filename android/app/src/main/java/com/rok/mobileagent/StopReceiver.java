package com.rok.mobileagent;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Local notification STOP action; cannot be invoked by other apps. */
public final class StopReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        context.getSharedPreferences("agent", Context.MODE_PRIVATE).edit()
                .putBoolean("allowed", false).putString("status", "Остановлено вручную").apply();
        AgentAccessibilityService service = AgentAccessibilityService.instance();
        if (service != null) service.stopNow("Остановлено через уведомление");
    }
}
