package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/** Construction never deletes. Both destructive paths require an explicit named choice. */
object DeleteCollectionItem {
    fun show(host: Activity, kind: String, id: String, title: String, removeLocal: () -> Unit, changed: () -> Unit): Dialog {
        require(kind in listOf("trip","car"))
        val label=if(kind=="car") "car" else "trip"
        val dialog=AlertDialog.Builder(host).setTitle("Delete $label: $title?")
            .setMessage("Delete from phone permanently removes this $label's saved details and media links from this phone only. Original photos/videos are NOT deleted. Other cars, trips and your profile stay.\n\nDelete from phone does NOT stop cloud sharing. Stop sharing & delete first verifies that this item's sharing has stopped for your currently signed-in Friends account, then deletes locally. Sharing through other accounts/devices and downloaded copies cannot be recalled. Private cloud files are not erased.")
            .setNegativeButton("Cancel",null)
            .setNeutralButton("Delete from phone",null)
            .setPositiveButton("Stop sharing & delete",null).create()
        fun local(message: String) {
            try {
                removeLocal();dialog.dismiss();changed()
                Toast.makeText(host,message,Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(host,e.message ?: "Couldn't delete the local entry. Please retry.",Toast.LENGTH_LONG).show()
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                local("$label deleted from this phone. Cloud sharing was not changed.")
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val client=RingClient(host)
                if(!client.signedIn()) {
                    Toast.makeText(host,"Sign into the Friends account that shared this item first. Nothing was deleted.",Toast.LENGTH_LONG).show()
                } else {
                    for(which in listOf(AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE)) dialog.getButton(which).isEnabled=false
                    dialog.setCancelable(false);dialog.setCanceledOnTouchOutside(false)
                    Thread {
                        val result=runCatching { client.stopSharingSource(kind,id) }
                        Handler(Looper.getMainLooper()).post {
                            if(host.isFinishing || host.isDestroyed) return@post
                            if(result.isSuccess) {
                                local("Sharing stopped for this Friends account; $label deleted from this phone.")
                            } else Toast.makeText(host,"Local entry kept. ${result.exceptionOrNull()?.message ?: "Could not verify that sharing stopped; retry when online."}",Toast.LENGTH_LONG).show()
                            if(dialog.isShowing) {
                                for(which in listOf(AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE)) dialog.getButton(which).isEnabled=true
                                dialog.setCancelable(true)
                            }
                        }
                    }.start()
                }
            }
        }
        dialog.show();return dialog
    }
}