package com.sandai.contact

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.provider.ContactsContract
import android.util.Log

class ContactInsertLauncher(
    private val activity: Activity,
) {
    data class LaunchResult(
        val launched: Boolean,
        val handler: String?,
        val strategy: String?,
        val error: String?,
    )

    fun launch(payload: ContactPayload): LaunchResult {
        val support = DeviceCapability.report(activity)
        if (support.harmonyOsNextLikely && !support.contactsInsertAvailable) {
            Log.w(TAG, "HarmonyOS NEXT-like device has no Contacts INSERT handler")
            return LaunchResult(false, null, null, "contacts_unavailable")
        }

        for (attempt in buildAttempts(payload)) {
            if (!canHandle(attempt.intent) && attempt.requireHandler) {
                Log.i(TAG, "Skipping ${attempt.strategy}; no handler for ${describe(attempt.intent)}")
                continue
            }
            try {
                activity.startActivity(attempt.intent)
                val handler = attempt.intent.component?.packageName
                    ?: attempt.intent.`package`
                    ?: resolvedPackage(attempt.intent)
                    ?: "system-default"
                Log.i(
                    TAG,
                    "Launched Contacts editor strategy=${attempt.strategy} handler=$handler ${support.summary()}",
                )
                return LaunchResult(true, handler, attempt.strategy, null)
            } catch (error: ActivityNotFoundException) {
                Log.w(TAG, "Contacts launch failed strategy=${attempt.strategy}", error)
            } catch (error: SecurityException) {
                Log.w(TAG, "Contacts launch blocked strategy=${attempt.strategy}", error)
            } catch (error: Exception) {
                Log.w(TAG, "Contacts launch threw strategy=${attempt.strategy}", error)
            }
        }

        Log.e(TAG, "No Contacts INSERT handler succeeded on ${support.summary()}")
        return LaunchResult(false, null, null, "contacts_unavailable")
    }

    private fun buildAttempts(payload: ContactPayload): List<LaunchAttempt> {
        val attempts = mutableListOf<LaunchAttempt>()
        val mimeTypes = listOf(
            ContactsContract.Contacts.CONTENT_TYPE,
            ContactsContract.RawContacts.CONTENT_TYPE,
            "vnd.android.cursor.dir/person",
        )

        // Prefer the device default Contacts app. Do not pin a manufacturer package first.
        for (mimeType in mimeTypes) {
            attempts.add(
                LaunchAttempt(
                    strategy = "default-insert-$mimeType",
                    intent = buildInsertIntent(payload, mimeType, packageName = null),
                    requireHandler = false,
                ),
            )
        }

        val discovered = discoverHandlers()
        for (handler in discovered) {
            attempts.add(
                LaunchAttempt(
                    strategy = "discovered-${handler.packageName}/${handler.activityName}",
                    intent = buildInsertIntent(
                        payload,
                        ContactsContract.Contacts.CONTENT_TYPE,
                        packageName = handler.packageName,
                        className = handler.activityName,
                    ),
                    requireHandler = true,
                ),
            )
        }

        for (packageName in DeviceCapability.KNOWN_CONTACTS_PACKAGES) {
            if (!DeviceCapability.isPackageInstalled(activity, packageName)) continue
            if (discovered.any { it.packageName == packageName }) continue
            attempts.add(
                LaunchAttempt(
                    strategy = "installed-package-$packageName",
                    intent = buildInsertIntent(
                        payload,
                        ContactsContract.Contacts.CONTENT_TYPE,
                        packageName = packageName,
                    ),
                    requireHandler = true,
                ),
            )
        }

        attempts.add(
            LaunchAttempt(
                strategy = "insert-content-uri",
                intent = buildInsertIntent(
                    payload,
                    mimeType = null,
                    packageName = null,
                    dataUri = ContactsContract.Contacts.CONTENT_URI,
                ),
                requireHandler = false,
            ),
        )
        attempts.add(
            LaunchAttempt(
                strategy = "insert-or-edit",
                intent = buildInsertIntent(
                    payload,
                    ContactsContract.Contacts.CONTENT_TYPE,
                    packageName = null,
                    action = Intent.ACTION_INSERT_OR_EDIT,
                ),
                requireHandler = false,
            ),
        )
        return attempts
    }

    private fun discoverHandlers(): List<HandlerTarget> {
        val handlers = linkedMapOf<String, HandlerTarget>()
        val probe = Intent(Intent.ACTION_INSERT).apply {
            type = ContactsContract.Contacts.CONTENT_TYPE
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        val matches = activity.packageManager.queryIntentActivities(
            probe,
            PackageManager.MATCH_ALL,
        )
        for (match in matches) {
            val target = handlerFrom(match) ?: continue
            handlers.putIfAbsent("${target.packageName}/${target.activityName}", target)
        }
        return handlers.values.toList()
    }

    private fun handlerFrom(match: ResolveInfo): HandlerTarget? {
        val info = match.activityInfo ?: return null
        val packageName = info.packageName?.trim().orEmpty()
        val activityName = info.name?.trim().orEmpty()
        if (packageName.isEmpty() || activityName.isEmpty()) return null
        if (packageName == activity.packageName) return null
        return HandlerTarget(packageName, activityName)
    }

    private fun buildInsertIntent(
        payload: ContactPayload,
        mimeType: String?,
        packageName: String?,
        className: String? = null,
        dataUri: android.net.Uri? = null,
        action: String = Intent.ACTION_INSERT,
    ): Intent {
        return Intent(action).apply {
            if (!mimeType.isNullOrBlank()) {
                type = mimeType
            }
            if (dataUri != null) {
                data = dataUri
            }
            addCategory(Intent.CATEGORY_DEFAULT)
            when {
                !packageName.isNullOrBlank() && !className.isNullOrBlank() -> {
                    setClassName(packageName, className)
                }
                !packageName.isNullOrBlank() -> {
                    setPackage(packageName)
                }
            }
            putExtra("finishActivityOnSaveCompleted", true)
            putExtraIfPresent(ContactsContract.Intents.Insert.NAME, payload.name)
            putExtraIfPresent(ContactsContract.Intents.Insert.PHONE, payload.phones.getOrNull(0))
            if (!payload.phones.getOrNull(0).isNullOrBlank()) {
                putExtra(
                    ContactsContract.Intents.Insert.PHONE_TYPE,
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                )
            }
            putExtraIfPresent(
                ContactsContract.Intents.Insert.SECONDARY_PHONE,
                payload.phones.getOrNull(1),
            )
            putExtraIfPresent(
                ContactsContract.Intents.Insert.TERTIARY_PHONE,
                payload.phones.getOrNull(2),
            )
            putExtraIfPresent(ContactsContract.Intents.Insert.EMAIL, payload.email)
            if (payload.email.isNotEmpty()) {
                putExtra(
                    ContactsContract.Intents.Insert.EMAIL_TYPE,
                    ContactsContract.CommonDataKinds.Email.TYPE_WORK,
                )
            }
            putExtraIfPresent(ContactsContract.Intents.Insert.COMPANY, payload.company)
            putExtraIfPresent(ContactsContract.Intents.Insert.JOB_TITLE, payload.title)
            putExtraIfPresent(ContactsContract.Intents.Insert.NOTES, payload.notes)
            val data = buildInsertData(payload)
            if (data.isNotEmpty()) {
                putParcelableArrayListExtra(ContactsContract.Intents.Insert.DATA, data)
            }
        }
    }

    private fun buildInsertData(payload: ContactPayload): ArrayList<ContentValues> {
        val data = ArrayList<ContentValues>()
        if (payload.name.isNotEmpty()) {
            data.add(
                ContentValues().apply {
                    put(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                    )
                    put(
                        ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,
                        payload.name,
                    )
                },
            )
        }
        if (payload.company.isNotEmpty() || payload.title.isNotEmpty()) {
            data.add(
                ContentValues().apply {
                    put(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
                    )
                    putIfPresent(
                        ContactsContract.CommonDataKinds.Organization.COMPANY,
                        payload.company,
                    )
                    putIfPresent(
                        ContactsContract.CommonDataKinds.Organization.TITLE,
                        payload.title,
                    )
                    put(
                        ContactsContract.CommonDataKinds.Organization.TYPE,
                        ContactsContract.CommonDataKinds.Organization.TYPE_WORK,
                    )
                },
            )
        }
        payload.phones.forEachIndexed { index, phone ->
            data.add(
                ContentValues().apply {
                    put(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                    )
                    put(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                    put(
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        if (index == 0) {
                            ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        } else {
                            ContactsContract.CommonDataKinds.Phone.TYPE_WORK
                        },
                    )
                },
            )
        }
        if (payload.email.isNotEmpty()) {
            data.add(
                ContentValues().apply {
                    put(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                    )
                    put(ContactsContract.CommonDataKinds.Email.ADDRESS, payload.email)
                    put(
                        ContactsContract.CommonDataKinds.Email.TYPE,
                        ContactsContract.CommonDataKinds.Email.TYPE_WORK,
                    )
                },
            )
        }
        return data
    }

    private fun canHandle(intent: Intent): Boolean {
        if (intent.component != null || !intent.`package`.isNullOrBlank()) {
            return intent.resolveActivity(activity.packageManager) != null ||
                activity.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                    .isNotEmpty()
        }
        return activity.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .isNotEmpty() ||
            intent.resolveActivity(activity.packageManager) != null
    }

    private fun resolvedPackage(intent: Intent): String? {
        return intent.resolveActivity(activity.packageManager)?.packageName
    }

    private fun describe(intent: Intent): String {
        return "action=${intent.action} type=${intent.type} data=${intent.data} " +
            "package=${intent.`package`} component=${intent.component}"
    }

    private fun ContentValues.putIfPresent(key: String, value: String) {
        val trimmed = value.trim()
        if (trimmed.isNotEmpty()) {
            put(key, trimmed)
        }
    }

    private fun Intent.putExtraIfPresent(key: String, value: String?) {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isNotEmpty()) {
            putExtra(key, trimmed)
        }
    }

    private data class LaunchAttempt(
        val strategy: String,
        val intent: Intent,
        val requireHandler: Boolean,
    )

    private data class HandlerTarget(
        val packageName: String,
        val activityName: String,
    )

    companion object {
        private const val TAG = "SandaiContact"
    }
}
