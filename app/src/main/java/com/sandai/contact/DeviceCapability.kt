package com.sandai.contact

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.ContactsContract
import android.util.Log

data class DeviceSupportReport(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val contactsHandlers: List<String>,
    val contactsInsertAvailable: Boolean,
    val harmonyOsNextLikely: Boolean,
) {
    fun summary(): String {
        val handlers = if (contactsHandlers.isEmpty()) {
            "none"
        } else {
            contactsHandlers.joinToString()
        }
        return "manufacturer=$manufacturer brand=$brand model=$model " +
            "android=$androidRelease sdk=$sdkInt handlers=$handlers " +
            "insertAvailable=$contactsInsertAvailable harmonyOsNextLikely=$harmonyOsNextLikely"
    }
}

object DeviceCapability {
    private const val TAG = "SandaiContact"

    val KNOWN_CONTACTS_PACKAGES = listOf(
        "com.google.android.contacts",
        "com.android.contacts",
        "com.samsung.android.app.contacts",
        "com.samsung.android.contacts",
        "com.huawei.contacts",
        "com.hihonor.contacts",
        "com.miui.contacts",
        "com.xiaomi.contacts",
        "com.coloros.contacts",
        "com.oplus.contacts",
        "com.oneplus.contacts",
        "com.vivo.contacts",
        "com.iqoo.contacts",
        "com.sonymobile.android.contacts",
        "com.motorola.contacts",
        "com.asus.contacts",
        "com.lge.contacts",
        "com.htc.contacts",
        "com.transsion.contacts",
        "com.android.contacts.honor",
    )

    fun report(context: Context): DeviceSupportReport {
        val handlers = queryInsertHandlers(context)
        val report = DeviceSupportReport(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            contactsHandlers = handlers,
            contactsInsertAvailable = handlers.isNotEmpty() || canStartInsert(context),
            harmonyOsNextLikely = isHarmonyOsNextLikely(),
        )
        Log.i(TAG, "Device support: ${report.summary()}")
        return report
    }

    fun queryInsertHandlers(context: Context): List<String> {
        val packages = linkedSetOf<String>()
        for (intent in probeIntents()) {
            val matches = context.packageManager.queryIntentActivities(
                intent,
                PackageManager.MATCH_ALL,
            )
            for (match in matches) {
                val packageName = match.activityInfo?.packageName?.trim().orEmpty()
                if (packageName.isNotEmpty()) {
                    packages.add(packageName)
                }
            }
        }
        for (packageName in KNOWN_CONTACTS_PACKAGES) {
            if (isPackageInstalled(context, packageName)) {
                packages.add(packageName)
            }
        }
        return packages.toList()
    }

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun isHarmonyOsNextLikely(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val brand = Build.BRAND.orEmpty()
        val huaweiFamily = listOf(manufacturer, brand).any {
            it.contains("huawei", ignoreCase = true) ||
                it.contains("honor", ignoreCase = true)
        }
        if (!huaweiFamily) return false

        val osName = systemProperty("ro.build.os.name")
        val platform = systemProperty("hw_sc.build.platform.version")
        val harmonyVersion = systemProperty("hw_sc.build.os.version")
        val nextMarkers = listOf(
            osName,
            platform,
            harmonyVersion,
            Build.DISPLAY.orEmpty(),
            Build.VERSION.INCREMENTAL.orEmpty(),
        )
        val markedNext = nextMarkers.any { value ->
            value.contains("HarmonyOS NEXT", ignoreCase = true) ||
                value.contains("OpenHarmony", ignoreCase = true)
        }
        val harmonyFive = osName.contains("Harmony", ignoreCase = true) &&
            (platform.startsWith("5.") || harmonyVersion.startsWith("5."))
        return markedNext || harmonyFive
    }

    private fun canStartInsert(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            type = ContactsContract.Contacts.CONTENT_TYPE
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        return intent.resolveActivity(context.packageManager) != null
    }

    private fun probeIntents(): List<Intent> {
        val mimeTypes = listOf(
            ContactsContract.Contacts.CONTENT_TYPE,
            ContactsContract.RawContacts.CONTENT_TYPE,
            "vnd.android.cursor.dir/person",
        )
        val intents = mutableListOf<Intent>()
        for (mimeType in mimeTypes) {
            intents.add(
                Intent(Intent.ACTION_INSERT).apply {
                    type = mimeType
                    addCategory(Intent.CATEGORY_DEFAULT)
                },
            )
            intents.add(
                Intent(Intent.ACTION_INSERT).apply {
                    type = mimeType
                },
            )
        }
        intents.add(
            Intent(Intent.ACTION_INSERT).apply {
                data = ContactsContract.Contacts.CONTENT_URI
            },
        )
        return intents
    }

    private fun systemProperty(key: String): String {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("get", String::class.java)
            (method.invoke(null, key) as? String).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }
}
