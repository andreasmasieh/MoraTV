package com.moratv.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast

/** Receives the result of an in-app update install session. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || ACTION_INSTALL_STATUS != intent.action) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            var confirm: Intent? = intent.getParcelableExtra(Intent.EXTRA_INTENT)
            if (confirm == null) {
                @Suppress("DEPRECATION")
                confirm = intent.getParcelableExtra("android.content.pm.extra.STATUS_INTENT")
            }
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(confirm)
                } catch (t: Throwable) {
                    Toast.makeText(
                        context,
                        "Could not open installer: ${t.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, "MoraTV updated", Toast.LENGTH_SHORT).show()
        } else {
            val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            Toast.makeText(
                context,
                "Install failed" + if (message == null) "" else ": $message",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS: String = "com.moratv.home.action.INSTALL_STATUS"
    }
}
