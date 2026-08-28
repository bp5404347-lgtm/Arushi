package com.example.data.bridge

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.webkit.JavascriptInterface

data class DeviceContact(
    val name: String,
    val number: String,
    val label: String = "Mobile"
)

data class ActionResult(
    val status: String, // SUCCESS, APP_NOT_INSTALLED, NOT_FOUND, MULTIPLE, ERROR
    val message: String,
    val actionType: String,
    val target: String,
    val detailNumber: String? = null,
    val matchedContacts: List<DeviceContact> = emptyList()
)

class ArushiNativeBridge(private val context: Context) {

    // Pre-populated default contacts for seamless testing on emulator/device
    val fallbackContacts = mutableListOf(
        DeviceContact("Mom", "+91 98765 43210", "Home"),
        DeviceContact("Dad", "+91 98765 43211", "Home"),
        DeviceContact("Rahul", "+91 98123 45678", "Work"),
        DeviceContact("Rahul Sharma", "+91 98999 11223", "Mobile"),
        DeviceContact("Priya Singh", "+91 97654 32109", "Mobile"),
        DeviceContact("Aman Verma", "+91 91234 56789", "Mobile"),
        DeviceContact("Dr. Rajesh", "+91 94567 89012", "Clinic")
    )

    private val packageMap = mapOf(
        "whatsapp" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "instagram" to "com.instagram.android",
        "chrome" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "spotify" to "com.spotify.music",
        "telegram" to "org.telegram.messenger",
        "gmail" to "com.google.android.gm",
        "calculator" to "com.google.android.calculator",
        "camera" to "com.google.android.GoogleCamera",
        "settings" to "com.android.settings"
    )

    @JavascriptInterface
    fun openApp(appName: String): String {
        val result = executeOpenApp(appName)
        return result.status
    }

    fun executeOpenApp(appName: String): ActionResult {
        val cleanName = appName.trim().lowercase()

        // Handle settings special intent
        if (cleanName.contains("setting")) {
            return try {
                val intent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                ActionResult(
                    status = "SUCCESS",
                    message = "Opening Settings...",
                    actionType = "open_app",
                    target = "Settings"
                )
            } catch (e: Exception) {
                ActionResult(
                    status = "ERROR",
                    message = "Could not open Settings: ${e.message}",
                    actionType = "open_app",
                    target = "Settings"
                )
            }
        }

        // Handle YouTube video / search query
        if (cleanName.startsWith("youtube ")) {
            val query = cleanName.removePrefix("youtube ").trim()
            return try {
                val intent = Intent(Intent.ACTION_SEARCH).apply {
                    setPackage("com.google.android.youtube")
                    putExtra("query", query)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                ActionResult(
                    status = "SUCCESS",
                    message = "Searching YouTube for: $query",
                    actionType = "open_app",
                    target = "YouTube: $query"
                )
            } catch (e: Exception) {
                // Fallback to browser YouTube search
                val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$query")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(webIntent)
                ActionResult(
                    status = "SUCCESS",
                    message = "Opening YouTube search in browser for: $query",
                    actionType = "open_app",
                    target = "YouTube: $query"
                )
            }
        }

        val targetPackage = packageMap[cleanName]

        // 1. Try known package
        if (targetPackage != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(targetPackage)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return ActionResult(
                    status = "SUCCESS",
                    message = "Opening $appName...",
                    actionType = "open_app",
                    target = appName.replaceFirstChar { it.uppercase() }
                )
            }
        }

        // 2. Try searching installed applications by label
        try {
            val pm = context.packageManager
            val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (app in installedApps) {
                val label = pm.getApplicationLabel(app).toString().lowercase()
                if (label == cleanName || label.contains(cleanName)) {
                    val launchIntent = pm.getLaunchIntentForPackage(app.packageName)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launchIntent)
                        return ActionResult(
                            status = "SUCCESS",
                            message = "Opening ${pm.getApplicationLabel(app)}...",
                            actionType = "open_app",
                            target = pm.getApplicationLabel(app).toString()
                        )
                    }
                }
            }
        } catch (e: Exception) {
            // ignore and fallback
        }

        // 3. Fallback: Browser Web or Market URI
        return try {
            val fallbackUrl = when (cleanName) {
                "whatsapp" -> "https://web.whatsapp.com"
                "youtube" -> "https://www.youtube.com"
                "instagram" -> "https://www.instagram.com"
                "spotify" -> "https://open.spotify.com"
                "maps" -> "https://maps.google.com"
                else -> "https://www.google.com/search?q=$appName"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(
                status = "SUCCESS",
                message = "Opened web version of $appName",
                actionType = "open_app",
                target = appName
            )
        } catch (e: Exception) {
            ActionResult(
                status = "APP_NOT_INSTALLED",
                message = "$appName is not installed on this device.",
                actionType = "open_app",
                target = appName
            )
        }
    }

    @JavascriptInterface
    fun makeCall(number: String): String {
        val result = executeMakeCall(number)
        return result.status
    }

    fun executeMakeCall(number: String): ActionResult {
        val cleanNumber = number.replace(Regex("[^0-9+]"), "")
        if (cleanNumber.isBlank()) {
            return ActionResult(
                status = "ERROR",
                message = "Invalid phone number provided.",
                actionType = "make_call",
                target = number
            )
        }

        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanNumber")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(
                status = "SUCCESS",
                message = "Initiating dialer for $cleanNumber",
                actionType = "make_call",
                target = cleanNumber,
                detailNumber = cleanNumber
            )
        } catch (e: Exception) {
            ActionResult(
                status = "ERROR",
                message = "Could not open dialer: ${e.message}",
                actionType = "make_call",
                target = cleanNumber
            )
        }
    }

    @JavascriptInterface
    fun callContact(name: String): String {
        val result = executeCallContact(name)
        return when (result.status) {
            "SUCCESS" -> result.detailNumber ?: "SUCCESS"
            "MULTIPLE" -> "MULTIPLE"
            else -> "NOT_FOUND"
        }
    }

    fun executeCallContact(name: String): ActionResult {
        val search = name.trim()
        val foundContacts = mutableListOf<DeviceContact>()

        // 1. Search real device contacts if permission exists
        if (context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            try {
                val cursor: Cursor? = context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                    ),
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                    arrayOf("%$search%"),
                    null
                )
                cursor?.use {
                    val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (it.moveToNext()) {
                        val contactName = it.getString(nameIdx)
                        val contactNumber = it.getString(numIdx)
                        if (!contactName.isNullOrBlank() && !contactNumber.isNullOrBlank()) {
                            foundContacts.add(DeviceContact(contactName, contactNumber))
                        }
                    }
                }
            } catch (e: Exception) {
                // proceed to fallback
            }
        }

        // 2. Search fallback contacts if not found in device
        if (foundContacts.isEmpty()) {
            val matchingFallback = fallbackContacts.filter {
                it.name.contains(search, ignoreCase = true) || search.contains(it.name, ignoreCase = true)
            }
            foundContacts.addAll(matchingFallback)
        }

        return when {
            foundContacts.size == 1 -> {
                val contact = foundContacts.first()
                val callResult = executeMakeCall(contact.number)
                ActionResult(
                    status = "SUCCESS",
                    message = "Calling ${contact.name} (${contact.number})...",
                    actionType = "call_contact",
                    target = contact.name,
                    detailNumber = contact.number,
                    matchedContacts = foundContacts
                )
            }
            foundContacts.size > 1 -> {
                ActionResult(
                    status = "MULTIPLE",
                    message = "Found ${foundContacts.size} contacts matching '$name'. Please choose one.",
                    actionType = "call_contact",
                    target = name,
                    matchedContacts = foundContacts
                )
            }
            else -> {
                ActionResult(
                    status = "NOT_FOUND",
                    message = "Could not find any contact named '$name'.",
                    actionType = "call_contact",
                    target = name
                )
            }
        }
    }
}
