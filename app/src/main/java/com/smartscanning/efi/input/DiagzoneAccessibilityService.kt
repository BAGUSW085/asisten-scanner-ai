package com.smartscanning.efi.input

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Rencana A (Utama): Pembaca teks langsung layar Diagzone Pro 2 via Android AccessibilityService.
 * - Menerapkan allowlist paket scanner (NFR-05) agar mengabaikan aplikasi pribadi lain.
 * - Menyediakan metode snapshot aktif agar Pantau Gerak (10 detik) dapat memicu polling periodik ~1-2 Hz.
 */
class DiagzoneAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: DiagzoneAccessibilityService? = null
            private set

        /**
         * Dipanggil oleh FloatingOverlayService setiap ~750ms saat Pantau Gerak atau sekali saat Tangkap DTC/FF.
         */
        fun triggerImmediateScan(): Boolean {
            val svc = instance ?: return false
            return svc.scanActiveWindowNow()
        }
    }

    private var lastEventScanMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        ScreenCaptureBus.setAccessibilityConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg == applicationContext.packageName) return

        ScreenCaptureBus.updateForegroundPackage(pkg)

        val task = ScreenCaptureBus.state.value.activeTask
        if (task == ActiveCaptureTask.IDLE) return

        if (!isAllowedPackage(pkg, task)) return

        val now = System.currentTimeMillis()
        if (now - lastEventScanMs < 350L) return
        lastEventScanMs = now

        scanActiveWindowNow()
    }

    override fun onInterrupt() {
        // Tidak ada aksi khusus saat interrupt
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
        ScreenCaptureBus.setAccessibilityConnected(false)
    }

    fun scanActiveWindowNow(): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        val task = ScreenCaptureBus.state.value.activeTask
        if (pkg == applicationContext.packageName) return false
        if (!isAllowedPackage(pkg, task)) return false

        val collected = mutableListOf<String>()
        collectTexts(root, collected, depth = 0)
        if (collected.isNotEmpty()) {
            ScreenCaptureBus.ingestRawScreenLines(pkg, collected)
            return true
        }
        return false
    }

    private fun isAllowedPackage(pkg: String, task: ActiveCaptureTask): Boolean {
        if (task == ActiveCaptureTask.PHASE0_DIAGNOSTIC_INSPECT && ScreenCaptureBus.inspectAnyPackageForPhase0) {
            return true
        }
        val prefixes = ScreenCaptureBus.allowlistPrefixes
        if (prefixes.isEmpty()) return true
        return prefixes.any { prefix ->
            prefix.isNotBlank() && pkg.startsWith(prefix.trim(), ignoreCase = true)
        }
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 24 || out.size >= 250) return
        val txt = node.text?.toString()?.trim()
        if (!txt.isNullOrEmpty()) {
            out.add(txt)
        } else {
            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrEmpty() && desc.length <= 60) {
                out.add(desc)
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                collectTexts(child, out, depth + 1)
            }
        }
    }
}
