package com.example.util

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

data class BackgroundCallReadinessStatus(
    val canFullScreenIntent: Boolean,
    val isBatteryUnrestricted: Boolean,
    val isChineseOem: Boolean,
    val manufacturerDisplayName: String
) {
    val needsAttention: Boolean
        get() = !canFullScreenIntent || !isBatteryUnrestricted
}

object BackgroundCallReadinessHelper {

    private val CHINESE_OEM_KEYWORDS = listOf(
        "xiaomi",
        "redmi",
        "poco",
        "vivo",
        "iqoo",
        "oppo",
        "realme",
        "oneplus",
        "huawei",
        "honor",
        "tecno",
        "infinix"
    )

    private val OEM_AUTO_START_COMPONENTS = listOf(
        // Xiaomi / Redmi / POCO (MIUI / HyperOS)
        ComponentName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity"
        ),
        // Vivo / iQOO (FuntouchOS / OriginOS)
        ComponentName(
            "com.iqoo.secure",
            "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
        ),
        ComponentName(
            "com.iqoo.secure",
            "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"
        ),
        ComponentName(
            "com.vivo.permissionmanager",
            "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
        ),
        // Oppo / Realme / OnePlus (ColorOS / Realme UI / OxygenOS)
        ComponentName(
            "com.coloros.safecenter",
            "com.coloros.safecenter.permission.startup.StartupAppListActivity"
        ),
        ComponentName(
            "com.coloros.safecenter",
            "com.coloros.safecenter.startupapp.StartupAppListActivity"
        ),
        ComponentName(
            "com.oppo.safe",
            "com.oppo.safe.permission.startup.StartupAppListActivity"
        ),
        ComponentName(
            "com.oplus.safecenter",
            "com.oplus.safecenter.permission.startup.StartupAppListActivity"
        ),
        // Huawei / Honor
        ComponentName(
            "com.huawei.systemmanager",
            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
        ),
        ComponentName(
            "com.huawei.systemmanager",
            "com.huawei.systemmanager.optimize.process.ProtectActivity"
        ),
        // Asus
        ComponentName(
            "com.asus.mobilemanager",
            "com.asus.mobilemanager.autostart.AutoStartActivity"
        ),
        // Transsion (Tecno / Infinix)
        ComponentName(
            "com.transsion.phonemanager",
            "com.itel.autobootmanager.activity.AutoBootMgrActivity"
        )
    )

    fun readStatus(context: Context): BackgroundCallReadinessStatus {
        val rawBrand = Build.MANUFACTURER.ifBlank { Build.BRAND }.trim()
        return BackgroundCallReadinessStatus(
            canFullScreenIntent = canUseFullScreenIntent(context),
            isBatteryUnrestricted = isIgnoringBatteryOptimizations(context),
            isChineseOem = isChineseOemBrand(),
            manufacturerDisplayName = rawBrand.replaceFirstChar { it.uppercase() }
        )
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val nm = context.getSystemService(NotificationManager::class.java) ?: return true
        return nm.canUseFullScreenIntent()
    }

    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        openAppDetailsSettings(context)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isSuccess) return
        openAppDetailsSettings(context)
    }

    fun isChineseOemBrand(): Boolean {
        val manufacturer = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()
        return CHINESE_OEM_KEYWORDS.any { keyword ->
            manufacturer.contains(keyword) || brand.contains(keyword)
        }
    }

    fun openAutoStartSettings(context: Context): Boolean {
        for (component in OEM_AUTO_START_COMPONENTS) {
            val intent = Intent().apply {
                this.component = component
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isSuccess) {
                return true
            }
        }
        openAppDetailsSettings(context)
        return false
    }

    fun openAppDetailsSettings(context: Context) {
        val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallbackIntent) }
    }
}
