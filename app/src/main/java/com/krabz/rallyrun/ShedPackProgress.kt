package com.krabz.rallyrun

import java.util.Locale

enum class ShedPackPhase { ACCOUNT, DOWNLOAD, ZIP_CHECK, INSTALL, ACTIVATE }

/** Stage-specific progress: a completed transfer is not an installed/verified pack. */
data class ShedPackProgress(val phase:ShedPackPhase,val completed:Long=0,val total:Long=0) {
    init { require(completed>=0 && total>=0 && (total==0L || completed<=total)) }
    val percent:Int? get()=if(total==0L) null else (completed*100/total).toInt()
    val label:String get()=when(phase) {
        ShedPackPhase.ACCOUNT -> "Checking your download access…"
        ShedPackPhase.DOWNLOAD -> String.format(Locale.ROOT,"Downloading · %.1f / %.1f MB · %d%%",completed/1_000_000.0,total/1_000_000.0,percent ?: 0)
        ShedPackPhase.ZIP_CHECK -> "Checking the downloaded ZIP checksum…"
        ShedPackPhase.INSTALL -> "Verifying and installing PDFs · $completed / $total"
        ShedPackPhase.ACTIVATE -> "Saving verified pack for offline use…"
    }
}